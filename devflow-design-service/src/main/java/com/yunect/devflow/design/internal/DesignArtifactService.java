package com.yunect.devflow.design.internal;
import com.yunect.devflow.design.api.*;
import com.yunect.devflow.project.api.*;
import com.yunect.devflow.security.api.TrustedRequestContext;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.util.*;
import javax.sql.DataSource;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.DataSourceTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;
public final class DesignArtifactService {
 @FunctionalInterface public interface RequirementValidator {void validate(TrustedRequestContext actor,ProjectRef project,UUID id,long version);}
 private final JdbcTemplate jdbc;private final TransactionTemplate tx;private final ProjectAccessPort access;private final RequirementValidator requirements;
 public DesignArtifactService(DataSource ds,ProjectAccessPort access,RequirementValidator requirements){this.jdbc=new JdbcTemplate(ds);this.tx=new TransactionTemplate(new DataSourceTransactionManager(ds));this.access=Objects.requireNonNull(access);this.requirements=Objects.requireNonNull(requirements);}
 private void authorize(TrustedRequestContext actor,ProjectRef project,boolean edit){access.requireAccess(actor,project,ProjectAction.VIEW);if(edit)access.requireAccess(actor,project,ProjectAction.EDIT_REQUIREMENT);}
 private void validate(TrustedRequestContext actor,ProjectRef project,UUID requirement,long requirementVersion,String title,String url,String notes){
  if(requirement==null || requirementVersion<1 || title==null || title.isBlank() || title.length()>255 || url==null || url.length()>2048 || notes==null || notes.getBytes(StandardCharsets.UTF_8).length>65536)throw new IllegalArgumentException("invalid artifact");
  try{var uri=URI.create(url);if(uri.getHost()==null || uri.getUserInfo()!=null || !("http".equalsIgnoreCase(uri.getScheme()) || "https".equalsIgnoreCase(uri.getScheme())))throw new IllegalArgumentException("invalid url");}catch(RuntimeException invalid){throw new IllegalArgumentException("invalid url",invalid);}
  requirements.validate(actor,project,requirement,requirementVersion);
 }
 private DesignArtifactVersion getUnchecked(ProjectRef project,UUID id,long version){
  return jdbc.query("SELECT h.requirement_id,v.requirement_version,v.title,v.url,v.notes,v.actor_issuer,v.actor_subject,v.created_at FROM design_artifact_heads h JOIN design_artifact_versions v ON v.artifact_id=h.id WHERE h.id=? AND BINARY h.tenant_id=BINARY ? AND BINARY h.project_id=BINARY ? AND v.version=?",(rs,n)->new DesignArtifactVersion(id,version,UUID.fromString(rs.getString(1)),rs.getLong(2),rs.getString(3),rs.getString(4),rs.getString(5),rs.getString(6),rs.getString(7),rs.getTimestamp(8).toLocalDateTime()),id.toString(),project.tenantId().value(),project.localId(),version).stream().findFirst().orElseThrow(()->new IllegalArgumentException("artifact not found"));
 }
 private void insert(TrustedRequestContext actor,UUID id,long version,long requirementVersion,String title,String url,String notes){jdbc.update("INSERT INTO design_artifact_versions VALUES (?,?,?,?,?,?,?,?,UTC_TIMESTAMP(6))",id.toString(),version,requirementVersion,title,url,notes,actor.subject().issuer(),actor.subject().subject());}
 public DesignArtifactVersion create(TrustedRequestContext actor,ProjectRef project,UUID id,UUID requirement,long requirementVersion,String title,String url,String notes){
  authorize(actor,project,true);if(id==null)throw new IllegalArgumentException("id required");validate(actor,project,requirement,requirementVersion,title,url,notes);
  try{return tx.execute(status->{authorize(actor,project,true);validate(actor,project,requirement,requirementVersion,title,url,notes);jdbc.update("INSERT INTO design_artifact_heads VALUES (?,?,?,?,?,?,?)",id.toString(),project.tenantId().value(),project.localId(),requirement.toString(),1,actor.subject().issuer(),actor.subject().subject());insert(actor,id,1,requirementVersion,title,url,notes);return getUnchecked(project,id,1);});}
  catch(DuplicateKeyException duplicate){authorize(actor,project,true);validate(actor,project,requirement,requirementVersion,title,url,notes);var owners=jdbc.query("SELECT creator_issuer,creator_subject FROM design_artifact_heads WHERE id=? AND BINARY tenant_id=BINARY ? AND BINARY project_id=BINARY ?",(rs,n)->actor.subject().issuer().equals(rs.getString(1)) && actor.subject().subject().equals(rs.getString(2)),id.toString(),project.tenantId().value(),project.localId());if(owners.size()!=1 || !owners.getFirst())throw new DesignArtifactConflictException();var value=getUnchecked(project,id,1);if(!value.requirementId().equals(requirement) || value.requirementVersion()!=requirementVersion || !value.title().equals(title) || !value.url().equals(url) || !value.notes().equals(notes))throw new DesignArtifactConflictException();return value;}
 }
 public DesignArtifactVersion revise(TrustedRequestContext actor,ProjectRef project,UUID id,long previous,UUID requirement,long requirementVersion,String title,String url,String notes){
  authorize(actor,project,true);if(id==null || previous<1 || previous==Long.MAX_VALUE)throw new IllegalArgumentException("invalid version");validate(actor,project,requirement,requirementVersion,title,url,notes);
  return tx.execute(status->{authorize(actor,project,true);validate(actor,project,requirement,requirementVersion,title,url,notes);int changed=jdbc.update("UPDATE design_artifact_heads SET current_version=? WHERE id=? AND BINARY tenant_id=BINARY ? AND BINARY project_id=BINARY ? AND requirement_id=? AND current_version=?",previous+1,id.toString(),project.tenantId().value(),project.localId(),requirement.toString(),previous);if(changed!=1)throw new DesignArtifactConflictException();insert(actor,id,previous+1,requirementVersion,title,url,notes);return getUnchecked(project,id,previous+1);});
 }
 public DesignArtifactVersion get(TrustedRequestContext actor,ProjectRef project,UUID id,long version){authorize(actor,project,false);if(id==null || version<1)throw new IllegalArgumentException("invalid version");return getUnchecked(project,id,version);}
 public DesignArtifactPage forRequirement(TrustedRequestContext actor,ProjectRef project,UUID requirement,UUID after,int limit){
  authorize(actor,project,false);if(requirement==null || limit<1 || limit>100)throw new IllegalArgumentException("invalid query");
  var rows=jdbc.query("SELECT h.id,v.version,v.requirement_version,v.title,v.url,v.notes,v.actor_issuer,v.actor_subject,v.created_at FROM design_artifact_heads h JOIN design_artifact_versions v ON v.artifact_id=h.id AND v.version=h.current_version WHERE BINARY h.tenant_id=BINARY ? AND BINARY h.project_id=BINARY ? AND h.requirement_id=? AND (? IS NULL OR h.id>?) ORDER BY h.id LIMIT ?",(rs,n)->new DesignArtifactVersion(UUID.fromString(rs.getString(1)),rs.getLong(2),requirement,rs.getLong(3),rs.getString(4),rs.getString(5),rs.getString(6),rs.getString(7),rs.getString(8),rs.getTimestamp(9).toLocalDateTime()),project.tenantId().value(),project.localId(),requirement.toString(),after==null?null:after.toString(),after==null?null:after.toString(),limit+1);
  boolean more=rows.size()>limit;var selected=more?rows.subList(0,limit):rows;return new DesignArtifactPage(selected,more?selected.getLast().id():null);
 }
 public DesignArtifactHistoryPage history(TrustedRequestContext actor,ProjectRef project,UUID id,Long before,int limit){
  authorize(actor,project,false);if(id==null || (before!=null && before<1) || limit<1 || limit>100)throw new IllegalArgumentException("invalid query");
  var rows=jdbc.query("SELECT v.version,h.requirement_id,v.requirement_version,v.title,v.url,v.notes,v.actor_issuer,v.actor_subject,v.created_at FROM design_artifact_versions v JOIN design_artifact_heads h ON h.id=v.artifact_id WHERE h.id=? AND BINARY h.tenant_id=BINARY ? AND BINARY h.project_id=BINARY ? AND (? IS NULL OR v.version<?) ORDER BY v.version DESC LIMIT ?",(rs,n)->new DesignArtifactVersion(id,rs.getLong(1),UUID.fromString(rs.getString(2)),rs.getLong(3),rs.getString(4),rs.getString(5),rs.getString(6),rs.getString(7),rs.getString(8),rs.getTimestamp(9).toLocalDateTime()),id.toString(),project.tenantId().value(),project.localId(),before,before,limit+1);
  boolean more=rows.size()>limit;var selected=more?rows.subList(0,limit):rows;return new DesignArtifactHistoryPage(selected,more?selected.getLast().version():null);
 }
}
