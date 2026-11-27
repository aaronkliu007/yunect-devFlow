package com.yunect.devflow.capacity.internal;
import com.yunect.devflow.capacity.api.PersonalCapacityRecord;
import com.yunect.devflow.capacity.api.PersonalCapacityRecordPort;
import com.yunect.devflow.security.api.SubjectRef;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.*;
import javax.sql.DataSource;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.DataSourceTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

/** Self-declared data only. It is not an attendance approval or a project allocation. */
public final class PersonalCapacityRecordService implements PersonalCapacityRecordPort {
 private final JdbcTemplate jdbc;private final TransactionTemplate tx;
 public PersonalCapacityRecordService(DataSource ds){jdbc=new JdbcTemplate(ds);tx=new TransactionTemplate(new DataSourceTransactionManager(ds));}
 private static void validate(SubjectRef user,LocalDate date){if(user==null||!user.active()||user.issuer().length()>255||user.subject().length()>255||!user.issuer().equals(user.issuer().strip())||!user.subject().equals(user.subject().strip()))throw new SecurityException("invalid subject");if(date==null)throw new IllegalArgumentException("date required");}
 private static BigDecimal hours(BigDecimal value){if(value==null)return null;try{value=value.setScale(2,java.math.RoundingMode.UNNECESSARY);}catch(ArithmeticException e){throw new IllegalArgumentException("invalid precision");}if(value.signum()<0||value.compareTo(new BigDecimal("24"))>0)throw new IllegalArgumentException("invalid hours");return value;}
 private static boolean eq(BigDecimal a,BigDecimal b){return a==null?b==null:b!=null&&a.compareTo(b)==0;}
 private static PersonalCapacityRecord map(java.sql.ResultSet r)throws java.sql.SQLException{return new PersonalCapacityRecord(r.getDate(1).toLocalDate(),r.getLong(2),UUID.fromString(r.getString(3)),r.getBigDecimal(4),r.getBigDecimal(5),r.getBigDecimal(6),r.getString(7),r.getTimestamp(8).toLocalDateTime());}
 public List<PersonalCapacityRecord> history(SubjectRef user,LocalDate date){validate(user,date);return jdbc.query("SELECT r.work_date,r.revision,r.request_id,r.standard_hours,r.leave_hours,r.overtime_hours,r.note,r.recorded_at FROM capacity_personal_revisions r JOIN capacity_owners o ON o.id=r.owner_id WHERE o.issuer=? AND o.subject_id=? AND r.work_date=? ORDER BY r.revision DESC LIMIT 100",(r,n)->map(r),user.issuer(),user.subject(),date);}
 public PersonalCapacityRecord get(SubjectRef user,LocalDate date){return history(user,date).stream().findFirst().orElse(null);}
 public PersonalCapacityRecord save(SubjectRef user,LocalDate date,UUID request,long expected,BigDecimal standard,BigDecimal leave,BigDecimal overtime,String note){
  validate(user,date);if(request==null||expected<0||note==null||note.length()>1000)throw new IllegalArgumentException("invalid input");var s=hours(standard);var l=hours(leave);var o=hours(overtime);if(s!=null&&l!=null&&l.compareTo(s)>0)throw new IllegalArgumentException("leave exceeds standard");if(s!=null&&l!=null&&o!=null&&s.subtract(l).add(o).compareTo(new BigDecimal("24"))>0)throw new IllegalArgumentException("daily capacity exceeds 24 hours");
  return tx.execute(status->{jdbc.update("INSERT INTO capacity_owners(issuer,subject_id) VALUES (?,?) ON DUPLICATE KEY UPDATE id=id",user.issuer(),user.subject());Long owner=jdbc.queryForObject("SELECT id FROM capacity_owners WHERE issuer=? AND subject_id=? FOR UPDATE",Long.class,user.issuer(),user.subject());
   var matches=jdbc.query("SELECT work_date,revision,request_id,standard_hours,leave_hours,overtime_hours,note,recorded_at FROM capacity_personal_revisions WHERE owner_id=? AND request_id=?",(r,n)->map(r),owner,request.toString());if(!matches.isEmpty()){var prior=matches.getFirst();if(!prior.date().equals(date)||prior.version()!=expected+1||!eq(prior.standardHours(),s)||!eq(prior.leaveHours(),l)||!eq(prior.overtimeHours(),o)||!prior.note().equals(note))throw new IllegalStateException("request conflict");return prior;}
   var current=get(user,date);long version=current==null?0:current.version();if(version!=expected)throw new IllegalStateException("version conflict");jdbc.update("INSERT INTO capacity_personal_revisions(owner_id,work_date,revision,request_id,standard_hours,leave_hours,overtime_hours,note,recorded_at) VALUES (?,?,?,?,?,?,?,?,UTC_TIMESTAMP(6))",owner,date,version+1,request.toString(),s,l,o,note);return get(user,date);
  });
 }
}
