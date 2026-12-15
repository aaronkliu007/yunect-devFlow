package com.yunect.devflow.workitem.internal;

import com.yunect.devflow.project.api.*;
import com.yunect.devflow.security.api.TrustedRequestContext;
import com.yunect.devflow.workitem.api.*;
import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.*;
import javax.sql.DataSource;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.DataSourceTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

/** All supplied work-item services must use this module's same transaction-bound data source. */
public final class JdbcDiscussionDraftCompletion implements DiscussionDraftCompletion {
    private final JdbcTemplate jdbc;
    private final TransactionTemplate transaction;
    private final ProjectAccessPort access;
    private final DiscussionDrafts drafts;
    private final IdempotentWorkItemCommandService commands;
    private final WorkItemDetailsService details;
    private final WorkItemQueryService queries;
    public JdbcDiscussionDraftCompletion(DataSource dataSource,ProjectAccessPort access,DiscussionDrafts drafts,IdempotentWorkItemCommandService commands,WorkItemDetailsService details,WorkItemQueryService queries){
        this.jdbc=new JdbcTemplate(Objects.requireNonNull(dataSource));this.transaction=new TransactionTemplate(new DataSourceTransactionManager(dataSource));
        this.access=Objects.requireNonNull(access);this.drafts=Objects.requireNonNull(drafts);this.commands=Objects.requireNonNull(commands);
        this.details=Objects.requireNonNull(details);this.queries=Objects.requireNonNull(queries);
    }
    @Override public WorkItemId confirm(TrustedRequestContext actor,String sessionId,ProjectRef project,UUID draftId,String title,WorkItemType type,String description) {
        Objects.requireNonNull(actor);Objects.requireNonNull(project);Objects.requireNonNull(draftId);Objects.requireNonNull(type);
        if(title==null||description==null||description.length()>16384||description.getBytes(StandardCharsets.UTF_8).length>65532)throw new IllegalArgumentException("Invalid draft confirmation");
        var command=new CreateWorkItemCommand(project,title,type);
        if(command.title().length()>255||command.title().getBytes(StandardCharsets.UTF_8).length>1020)throw new IllegalArgumentException("Invalid draft title");
        var next=new WorkItemDetails(description,"","","");var hash=fingerprint(command.title(),type.name(),description);
        authorize(actor,project);requireDraft(actor,sessionId,project,draftId);
        try {
            return Objects.requireNonNull(transaction.execute(tx->{
                authorize(actor,project);var draft=requireDraft(actor,sessionId,project,draftId);
                var item=new WorkItemId(UUID.randomUUID());
                jdbc.update("INSERT INTO work_item_discussion_draft_receipt (draft_id,request_hash,work_item_id,tenant_id,project_id,owner_hash,conversation_id) VALUES (?,?,?,?,?,?,?)",draftId.toString(),hash,item.value().toString(),project.tenantId().value(),project.localId(),owner(actor),draft.conversationId());
                for(int i=0;i<draft.messageIds().size();i++)jdbc.update("INSERT INTO work_item_discussion_receipt_message (draft_id,source_order,message_id) VALUES (?,?,?)",draftId.toString(),i,draft.messageIds().get(i));
                var created=commands.create(actor,item,command);
                details.updateDetails(actor,project,item,created.version(),next);
                authorize(actor,project);
                return item;
            }));
        } catch(DuplicateKeyException duplicate) {
            authorize(actor,project);requireDraft(actor,sessionId,project,draftId);
            var rows=jdbc.query("SELECT request_hash,work_item_id FROM work_item_discussion_draft_receipt WHERE draft_id=?",(rs,n)->new Receipt(rs.getString(1),rs.getString(2)),draftId.toString());
            if(rows.size()!=1||!MessageDigest.isEqual(hash.getBytes(StandardCharsets.US_ASCII),rows.getFirst().hash().getBytes(StandardCharsets.US_ASCII)))throw new WorkItemConflictException();
            var item=new WorkItemId(UUID.fromString(rows.getFirst().itemId()));
            queries.get(actor,project,item);authorize(actor,project);return item;
        }
    }
    @Override public Optional<WorkItemId> find(TrustedRequestContext actor,String sessionId,ProjectRef project,UUID draftId) {
        Objects.requireNonNull(actor);Objects.requireNonNull(project);Objects.requireNonNull(draftId);
        authorize(actor,project);requireDraft(actor,sessionId,project,draftId);
        var rows=jdbc.query("SELECT work_item_id FROM work_item_discussion_draft_receipt WHERE draft_id=?",(rs,n)->new WorkItemId(UUID.fromString(rs.getString(1))),draftId.toString());
        if(rows.isEmpty())return Optional.empty();
        if(rows.size()!=1)throw new IllegalStateException("Invalid receipt");
        var id=rows.getFirst();queries.get(actor,project,id);authorize(actor,project);requireDraft(actor,sessionId,project,draftId);
        return Optional.of(id);
    }
    @Override public Optional<Recovery> recover(TrustedRequestContext actor,ProjectRef project,UUID draftId) {
        Objects.requireNonNull(actor);Objects.requireNonNull(project);Objects.requireNonNull(draftId);
        authorizeRecovery(actor,project);
        var rows=jdbc.query("SELECT work_item_id,tenant_id,project_id,owner_hash,conversation_id FROM work_item_discussion_draft_receipt WHERE draft_id=?",
            (rs,n)->new RecoveryRow(rs.getString(1),rs.getString(2),rs.getString(3),rs.getString(4),rs.getString(5)),draftId.toString());
        if(rows.isEmpty())return Optional.empty();if(rows.size()!=1)throw new IllegalStateException("Invalid receipt");
        var row=rows.getFirst();if(!project.tenantId().value().equals(row.tenant())||!project.localId().equals(row.project())||!MessageDigest.isEqual(owner(actor).getBytes(StandardCharsets.US_ASCII),row.owner().getBytes(StandardCharsets.US_ASCII)))return Optional.empty();
        var ids=jdbc.query("SELECT message_id FROM work_item_discussion_receipt_message WHERE draft_id=? ORDER BY source_order",(rs,n)->rs.getString(1),draftId.toString());
        if(ids.isEmpty()||ids.size()>20||new HashSet<>(ids).size()!=ids.size()||row.conversation()==null||row.conversation().isBlank())throw new IllegalStateException("Invalid receipt source");
        var item=new WorkItemId(UUID.fromString(row.itemId()));queries.get(actor,project,item);authorizeRecovery(actor,project);
        return Optional.of(new Recovery(item,row.conversation(),ids));
    }
    private DiscussionDrafts.Draft requireDraft(TrustedRequestContext actor,String sessionId,ProjectRef project,UUID id){
        return drafts.find(actor,sessionId,project,id).orElseThrow(()->new SecurityException("Draft unavailable"));
    }
    private void authorizeRecovery(TrustedRequestContext actor,ProjectRef project){access.requireAccess(actor,project,ProjectAction.VIEW);access.requireAccess(actor,project,ProjectAction.UPDATE_WORK_ITEM);}
    private void authorize(TrustedRequestContext actor,ProjectRef project){
        access.requireAccess(actor,project,ProjectAction.VIEW);access.requireAccess(actor,project,ProjectAction.CREATE_WORK_ITEM);access.requireAccess(actor,project,ProjectAction.UPDATE_WORK_ITEM);
    }
    private static String fingerprint(String... values){
        try {var digest=MessageDigest.getInstance("SHA-256");
            for(var value:List.of("devflow-draft-confirm-v1",values[0],values[1],values[2])){var bytes=value.getBytes(StandardCharsets.UTF_8);digest.update(ByteBuffer.allocate(4).putInt(bytes.length).array());digest.update(bytes);}
            return HexFormat.of().formatHex(digest.digest());
        }catch(java.security.NoSuchAlgorithmException impossible){throw new IllegalStateException(impossible);}
    }
    private static String owner(TrustedRequestContext actor){
        try {var digest=MessageDigest.getInstance("SHA-256");for(var value:List.of("devflow-draft-recovery-v1",actor.subject().issuer(),actor.tenantId().value(),actor.subject().subject())){var bytes=value.getBytes(StandardCharsets.UTF_8);digest.update(ByteBuffer.allocate(4).putInt(bytes.length).array());digest.update(bytes);}return HexFormat.of().formatHex(digest.digest());}
        catch(java.security.NoSuchAlgorithmException impossible){throw new IllegalStateException(impossible);}
    }
    private record Receipt(String hash,String itemId) { }
    private record RecoveryRow(String itemId,String tenant,String project,String owner,String conversation) { }
}
