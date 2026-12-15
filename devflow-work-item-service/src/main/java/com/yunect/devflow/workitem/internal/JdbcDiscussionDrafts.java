package com.yunect.devflow.workitem.internal;

import com.yunect.devflow.project.api.*;
import com.yunect.devflow.security.api.TrustedRequestContext;
import com.yunect.devflow.workitem.api.*;
import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.time.*;
import java.util.*;
import javax.sql.DataSource;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.DataSourceTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

/** The caller must supply an authenticated session id from a verified access token. */
public final class JdbcDiscussionDrafts implements DiscussionDrafts {
    private final JdbcTemplate jdbc;
    private final TransactionTemplate transaction;
    private final ProjectAccessPort access;
    private final Clock clock;
    public JdbcDiscussionDrafts(DataSource dataSource,ProjectAccessPort access,Clock clock) {
        this.jdbc=new JdbcTemplate(Objects.requireNonNull(dataSource));
        this.transaction=new TransactionTemplate(new DataSourceTransactionManager(dataSource));
        this.access=Objects.requireNonNull(access);this.clock=Objects.requireNonNull(clock);
    }
    @Override public void put(TrustedRequestContext actor,String sessionId,Input input) {
        Objects.requireNonNull(input);Objects.requireNonNull(input.id());Objects.requireNonNull(input.project());
        validate(sessionId,256);validate(input.conversationId(),128);
        if(input.text()==null||input.text().length()>16384||input.text().getBytes(StandardCharsets.UTF_8).length>65532
            ||input.messageIds()==null||input.messageIds().isEmpty()||input.messageIds().size()>20)throw new IllegalArgumentException("Invalid discussion draft");
        input.messageIds().forEach(id->validate(id,128));
        if(new HashSet<>(input.messageIds()).size()!=input.messageIds().size())throw new IllegalArgumentException("Invalid discussion draft");
        var project=input.project();authorize(actor,project);var owner=owner(actor,sessionId);
        try {
            transaction.executeWithoutResult(tx->{
                authorize(actor,project);
                jdbc.update("INSERT INTO work_item_discussion_draft (draft_id,tenant_id,project_id,owner_hash,content,conversation_id,expires_epoch_ms) VALUES (?,?,?,?,?,?,?)",
                    input.id().toString(),project.tenantId().value(),project.localId(),owner,input.text(),input.conversationId(),clock.instant().plus(Duration.ofHours(24)).toEpochMilli());
                for(int i=0;i<input.messageIds().size();i++)jdbc.update("INSERT INTO work_item_discussion_draft_message (draft_id,source_order,message_id) VALUES (?,?,?)",input.id().toString(),i,input.messageIds().get(i));
            });
        } catch(DuplicateKeyException duplicate) {
            var existing=find(actor,sessionId,project,input.id());
            if(existing.isEmpty()||!existing.get().text().equals(input.text())||!existing.get().conversationId().equals(input.conversationId())||!existing.get().messageIds().equals(input.messageIds()))
                throw new WorkItemConflictException();
        }
    }
    @Override public Optional<Draft> find(TrustedRequestContext actor,String sessionId,ProjectRef project,UUID id) {
        Objects.requireNonNull(project);Objects.requireNonNull(id);validate(sessionId,256);authorize(actor,project);
        String expected=owner(actor,sessionId);
        var rows=jdbc.query("SELECT tenant_id,project_id,owner_hash,content,conversation_id,expires_epoch_ms FROM work_item_discussion_draft WHERE draft_id=?",
            (rs,n)->new Stored(rs.getString(1),rs.getString(2),rs.getString(3),rs.getString(4),rs.getString(5),rs.getLong(6)),id.toString());
        if(rows.size()!=1)return Optional.empty();var row=rows.getFirst();
        if(!project.tenantId().value().equals(row.tenant())||!project.localId().equals(row.project())||!MessageDigest.isEqual(expected.getBytes(StandardCharsets.US_ASCII),row.owner().getBytes(StandardCharsets.US_ASCII))||clock.millis()>=row.expires())return Optional.empty();
        var ids=jdbc.query("SELECT message_id FROM work_item_discussion_draft_message WHERE draft_id=? ORDER BY source_order",(rs,n)->rs.getString(1),id.toString());
        if(ids.isEmpty()||ids.size()>20)throw new IllegalStateException("Invalid draft storage");
        authorize(actor,project);
        return Optional.of(new Draft(id,project,row.text(),row.conversation(),ids,Instant.ofEpochMilli(row.expires())));
    }
    private void authorize(TrustedRequestContext actor,ProjectRef project) {
        Objects.requireNonNull(actor);access.requireAccess(actor,project,ProjectAction.VIEW);access.requireAccess(actor,project,ProjectAction.CREATE_WORK_ITEM);
    }
    private static void validate(String text,int max) {
        if(text==null||text.isBlank()||text.length()>max||text.chars().anyMatch(Character::isISOControl))throw new IllegalArgumentException("Invalid draft identity");
    }
    private static String owner(TrustedRequestContext actor,String sessionId) {
        try {
            var hash=MessageDigest.getInstance("SHA-256");
            for(var value:List.of("devflow-discussion-draft-v1",actor.subject().issuer(),actor.tenantId().value(),actor.subject().subject(),sessionId)) {
                var bytes=value.getBytes(StandardCharsets.UTF_8);hash.update(ByteBuffer.allocate(4).putInt(bytes.length).array());hash.update(bytes);
            }
            return HexFormat.of().formatHex(hash.digest());
        } catch(java.security.NoSuchAlgorithmException impossible){throw new IllegalStateException(impossible);}
    }
    private record Stored(String tenant,String project,String owner,String text,String conversation,long expires) { }
}
