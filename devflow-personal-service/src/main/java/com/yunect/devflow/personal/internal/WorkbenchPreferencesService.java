package com.yunect.devflow.personal.internal;
import com.yunect.devflow.personal.api.*;
import com.yunect.devflow.security.api.SubjectRef;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.DataSourceTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;
import javax.sql.DataSource;
import java.util.*;
public final class WorkbenchPreferencesService implements WorkbenchPreferencesPort {
 public static final List<String> WIDGETS=List.of("personal-search","work-items","recent-projects","requirement-acceptance","test-assignments","test-reviews","design-reviews","weekly-reports","release-reviews","personal-metrics");
 private static final List<String> DEFAULT_WIDGETS=WIDGETS.stream().filter(id->!id.equals("personal-metrics")).toList();
 private static final Set<String> PRESETS=Set.of("default","project-manager","product","technical-manager","test-manager","developer","tester");
 private final JdbcTemplate jdbc;private final TransactionTemplate tx;
 public WorkbenchPreferencesService(DataSource ds){jdbc=new JdbcTemplate(ds);tx=new TransactionTemplate(new DataSourceTransactionManager(ds));}
 private void validate(SubjectRef subject){if(subject==null || !subject.active() || subject.issuer().length()>255 || subject.subject().length()>255 || !subject.issuer().equals(subject.issuer().strip()) || !subject.subject().equals(subject.subject().strip()))throw new SecurityException("invalid subject");}
 private List<String> parseList(String value){return value.isEmpty()?List.of():List.of(value.split(","));}
 private WorkbenchPreferences row(long revision,String preset,String order,String hidden){return new WorkbenchPreferences(revision,preset,parseList(order),new LinkedHashSet<>(parseList(hidden)));}
 private WorkbenchPreferences head(SubjectRef subject,boolean lock){return jdbc.query("SELECT revision,preset,widget_order,hidden_widgets FROM workbench_preferences WHERE issuer=? AND subject_id=?"+(lock?" FOR UPDATE":""),(r,n)->row(r.getLong(1),r.getString(2),r.getString(3),r.getString(4)),subject.issuer(),subject.subject()).stream().findFirst().orElse(new WorkbenchPreferences(0,"default",DEFAULT_WIDGETS,Set.of()));}
 private Optional<WorkbenchPreferences> prior(SubjectRef user,long expected,UUID request,String preset,String order,String hidden,boolean lock){return jdbc.query("SELECT issuer,subject_id,revision,preset,widget_order,hidden_widgets FROM workbench_preference_events WHERE request_id=?"+(lock?" FOR UPDATE":""),(r,n)->{if(!user.issuer().equals(r.getString(1)) || !user.subject().equals(r.getString(2)) || r.getLong(3)!=expected+1 || !preset.equals(r.getString(4)) || !order.equals(r.getString(5)) || !hidden.equals(r.getString(6)))throw new WorkbenchPreferencesConflictException();return row(r.getLong(3),r.getString(4),r.getString(5),r.getString(6));},request.toString()).stream().findFirst();}
 @Override public WorkbenchPreferences get(SubjectRef subject){validate(subject);return head(subject,false);}
 @Override public WorkbenchPreferences save(SubjectRef user,long expected,UUID request,String preset,List<String> order,Set<String> hidden){
  validate(user);if(expected<0 || expected==Long.MAX_VALUE || request==null || preset==null || !PRESETS.contains(preset) || order==null || order.isEmpty() || order.size()>WIDGETS.size() || order.stream().anyMatch(x->x==null || !WIDGETS.contains(x)) || new HashSet<>(order).size()!=order.size() || hidden==null || hidden.size()>WIDGETS.size() || hidden.stream().anyMatch(x->x==null || !WIDGETS.contains(x)))throw new IllegalArgumentException("invalid preferences");String encodedOrder=String.join(",",order),encodedHidden=String.join(",",hidden.stream().sorted().toList());
  try{return tx.execute(status->{var existing=prior(user,expected,request,preset,encodedOrder,encodedHidden,false);if(existing.isPresent())return existing.get();jdbc.update("INSERT INTO workbench_preferences(issuer,subject_id,revision,preset,widget_order,hidden_widgets) VALUES (?,?,0,'default',?,'') ON DUPLICATE KEY UPDATE issuer=issuer",user.issuer(),user.subject(),String.join(",",DEFAULT_WIDGETS));var old=head(user,true);existing=prior(user,expected,request,preset,encodedOrder,encodedHidden,true);if(existing.isPresent())return existing.get();if(old.revision()!=expected)throw new WorkbenchPreferencesConflictException();jdbc.update("UPDATE workbench_preferences SET revision=?,preset=?,widget_order=?,hidden_widgets=? WHERE issuer=? AND subject_id=?",expected+1,preset,encodedOrder,encodedHidden,user.issuer(),user.subject());jdbc.update("INSERT INTO workbench_preference_events(request_id,issuer,subject_id,revision,preset,widget_order,hidden_widgets,created_at) VALUES (?,?,?,?,?,?,?,UTC_TIMESTAMP(6))",request.toString(),user.issuer(),user.subject(),expected+1,preset,encodedOrder,encodedHidden);return row(expected+1,preset,encodedOrder,encodedHidden);});}catch(DuplicateKeyException e){throw new WorkbenchPreferencesConflictException();}
 }
}
