package com.shoppingmall.agent;
import java.util.*;
import java.sql.*;
import java.nio.file.*;
import java.lang.reflect.*;
import org.sqlite.*;
import org.springframework.jdbc.core.*;
import org.springframework.jdbc.datasource.*;
import org.springframework.aop.framework.ProxyFactory;
import org.springframework.test.web.servlet.*;
import org.springframework.test.web.servlet.setup.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;
import org.springframework.mock.env.MockEnvironment;
import org.springframework.mock.web.MockHttpSession;
import org.springframework.context.annotation.AnnotationConfigApplicationContext;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import com.shoppingmall.common.crypto.CryptoService;
import com.shoppingmall.admin.web.AdminAuthController;

import com.shoppingmall.admin.*;
import com.shoppingmall.admin.service.*;
import com.shoppingmall.privacy.*;

import tools.jackson.databind.json.JsonMapper;
import tools.jackson.databind.JsonNode;

/** MockMvc + SQLite. 합성 계정과 임시 키로 로그인부터 승인까지 실제 컨트롤러를 호출한다. */
public class LocalFlow {
 // SQLite는 IMMEDIATE로 쓰기를 직렬화한다. MySQL의 행 잠금 시험과 분리한다.
 /** MySQL 문법(LAST_INSERT_ID, NOW, INTERVAL, FOR UPDATE, IF 등)으로 쓴 SQL을 SQLite에서 돌아가는 글로 바꿔 돌려준다. */
 static String translate(String sql) {
   return sql.replace("LAST_INSERT_ID()","last_insert_rowid()").replace("CURDATE()","current_date")
   .replace("NOW(6)","CURRENT_TIMESTAMP").replace("NOW()","CURRENT_TIMESTAMP")
   .replace("CURRENT_TIMESTAMP+INTERVAL 15 MINUTE","datetime('now','+15 minutes')")
   .replace("CURRENT_TIMESTAMP-INTERVAL 15 MINUTE","datetime('now','-15 minutes')")
   .replace("c.created_at + INTERVAL 15 MINUTE","datetime(c.created_at,'+15 minutes')")
   .replace("CURRENT_TIMESTAMP-INTERVAL 5 YEAR","datetime('now','-5 years')")
   .replace("CURRENT_TIMESTAMP-INTERVAL ? DAY","datetime('now','-'||?||' days')")
   .replace("TIMESTAMPDIFF(HOUR,agent_session_last_used_at + INTERVAL ? DAY,CURRENT_TIMESTAMP)","CAST((julianday('now')-julianday(agent_session_last_used_at)-?)*24 AS INT)")
   .replace("l.accessed_at - INTERVAL ? MINUTE","datetime(l.accessed_at,'-'||?||' minutes')")
   .replace("CURRENT_TIMESTAMP - INTERVAL ? MINUTE","datetime('now','-'||?||' minutes')")
   .replace("CAST(? AS JSON)","?").replace("FOR UPDATE","").replace("IF(","iif(");
 }
 /**
  * JDBC 객체(Connection·Statement·ResultSet)를 프록시로 감싼다.
  * prepare·execute로 들어오는 SQL은 translate로 바꾸고, 돌려받은 Statement·ResultSet도 다시 감싼다.
  */
 static <T> T wrap(T obj,Class<T> type){
   return type.cast(Proxy.newProxyInstance(type.getClassLoader(),new Class[]{type},(p,m,args)->{
      if(args!=null && args.length>0 && args[0] instanceof String s && (m.getName().startsWith("prepare")||m.getName().startsWith("execute"))) args[0]=translate(s);
      try {
        // SQLite JDBC는 NULL의 형식 지정 조회에서 예외를 던질 수 있다.
        if (obj instanceof ResultSet rs && m.getName().equals("getObject") && args.length==2
                && args[0] instanceof String label && rs.getObject(label)==null) return null;
        Object out=m.invoke(obj,args);
        if (m.getName().equals("executeQuery")) return wrap((ResultSet)out,ResultSet.class);
        if (m.getName().equals("prepareStatement") && out instanceof PreparedStatement ps) return wrap(ps,PreparedStatement.class);
        if(m.getName().equals("createStatement"))return wrap((Statement)out,Statement.class);
        return out;
      } catch(InvocationTargetException e){throw e.getCause();}
   }));
 }
 /** SQLite 데이터소스. 연결마다 MySQL의 SHA2 함수를 SHA-256으로 흉내 내 등록하고, 연결을 wrap으로 감싸 돌려준다. */
 static class DS extends SQLiteDataSource {
    /** 새 SQLite 연결을 열고 SHA2 함수를 등록한 뒤 SQL 변환 프록시로 감싸 돌려준다. */
    public Connection getConnection()throws SQLException{
      var c=super.getConnection();
      Function.create(c,"SHA2",new Function(){ protected void xFunc() throws SQLException {
        try{ result(HexFormat.of().formatHex(java.security.MessageDigest.getInstance("SHA-256").digest(value_blob(0)))); }
        catch(Exception e){throw new SQLException(e);}
      }});
      return wrap(c,Connection.class);
    }
 }
 final DS ds=new DS();
 final JdbcTemplate db=new JdbcTemplate(ds);
 final JsonMapper json=JsonMapper.builder().build();
 MockMvc mvc;
 OperationsRunner runner;
 MockHttpSession session;
 final String password=UUID.randomUUID().toString();
 /** 32바이트 무작위 값을 만들어 Base64 글로 돌려준다. 시험에서만 쓰는 임시 암호화 키. */
 static String temporaryKey(){
   byte[] key=new byte[32];
   new java.security.SecureRandom().nextBytes(key);
   return Base64.getEncoder().encodeToString(key);
 }
 /**
  * path의 SQLite 파일에 시험용 스키마와 합성 관리자 7·8번을 만들고,
  * 인증·운영 점검·복구 서비스와 컨트롤러를 실제 클래스로 묶어 MockMvc를 준비한다.
  */
 LocalFlow(String path){
  ds.setUrl("jdbc:sqlite:"+path); ds.setTransactionMode("IMMEDIATE");
  new org.springframework.jdbc.datasource.init.ResourceDatabasePopulator(
      new org.springframework.core.io.FileSystemResource("ops/agent-lab/schema.sql")).execute(ds);
  var tx=new DataSourceTransactionManager(ds);
  var encoder=new BCryptPasswordEncoder();
  for(int id:List.of(7,8)){
    db.update("INSERT INTO admin(admin_id,admin_login_identifier,admin_name,admin_password_hash) VALUES (?,?,?,?)",
        id,"lab"+id,"demo",encoder.encode(password));
  }
  var service=new AdminAuthService(db,encoder,new CryptoService(temporaryKey(),temporaryKey()),new AccessLog(db));
  org.springframework.test.util.ReflectionTestUtils.setField(service,"twoFactorRequired",true);
  var authentication=new ProxyFactory(service);
  var transactions=new org.springframework.transaction.interceptor.TransactionInterceptor();
  transactions.setTransactionManager(tx);
  transactions.setTransactionAttributeSource(new org.springframework.transaction.annotation.AnnotationTransactionAttributeSource());
  authentication.addAdvice(transactions);
  var auth=(AdminAuthService)authentication.getProxy();
  var env=new MockEnvironment();
  var gate=new AdminGate(auth,new AccessLog(db),tx);
  var orders=new OrderEvidence(db);
  var recovery=new RecoverySimulation(db,orders,gate,env);
  var privacy=new OrderPrivacyService(db);
  var checks=new OperationalChecks(db,env,new io.micrometer.core.instrument.simple.SimpleMeterRegistry(),
       new PrivacyJobs(db,null,privacy),privacy,new com.shoppingmall.member.service.LogSmsSender());
  runner=new OperationsRunner(db,env,tx,checks,new ToolAudit(db),orders,recovery);
  var proxy=new ProxyFactory(new OperationsController(runner,auth,orders,db));
  proxy.setProxyTargetClass(true);
  try(var context=new AnnotationConfigApplicationContext()){
    context.getEnvironment().getPropertySources().addFirst(new org.springframework.core.env.MapPropertySource("lab",Map.of("admin.allowed-ips","")));
    context.registerBean(AdminGate.class,()->gate);
    context.register(AdminWebConfig.class);
    context.refresh();
    proxy.addAdvisor(context.getBean("adminApiAdvisor",org.springframework.aop.Advisor.class));
  }
  mvc=MockMvcBuilders.standaloneSetup(proxy.getProxy(),new AdminAuthController(auth),new AdminAgentController(null,recovery,auth))
       .setControllerAdvice(new com.shoppingmall.common.web.GlobalExceptionHandler()).build();
 }
 /**
  * /api/admin/{path}를 호출한다. payload가 없으면 GET, 있으면 JSON POST.
  * 로그인 호출이면 세션을 기억하고, 응답 상태가 expected와 다르면 실패시킨다. 응답 JSON을 돌려준다.
  */
 JsonNode api(String path,String payload,int expected) throws Exception{
   String url="/api/admin/"+path;
   var q=payload==null?get(url):post(url).contentType("application/json").content(payload);
   if(session!=null) q.session(session);
   var response=mvc.perform(q).andReturn();
   if(path.equals("auth/login")) session=(MockHttpSession)response.getRequest().getSession(false);
   var res=response.getResponse();
   String text=res.getContentAsString(java.nio.charset.StandardCharsets.UTF_8);
   if(res.getStatus()!=expected)throw new AssertionError(url+" "+res.getStatus());
   if(text.startsWith("event:"))return json.readTree(text.split("data: ")[1]);
   return json.readTree(text);
 }
 /** 에이전트(role)를 input으로 실행하고 이벤트 스트림이 끝날 때까지 기다린 뒤, 실행 결과가 DONE인지 확인해 돌려준다. */
 JsonNode run(String role,String input)throws Exception{
   long id=api("agents/"+role+"/runs",input,200).path("id").asLong();
   var events=mvc.perform(get("/api/admin/agent-runs/"+id+"/events").session(session)).andReturn();
   if(events.getRequest().isAsyncStarted())events.getAsyncResult(5000);
   var data=api("agent-runs/"+id,null,200);
   System.out.println(role+" "+id+" "+data.path("status")+" findings="+data.at("/report/findings").size());
   if(!data.path("status").asString().equals("DONE")||!events.getResponse().getContentAsString().contains("event:done"))throw new AssertionError(events.getResponse().getContentAsString()+data);
   return data;
 }
 /** 관리자 id로 로그인하고 2단계 인증(TOTP)을 설정·통과해 로그인된 세션을 돌려준다. */
 MockHttpSession login(int id)throws Exception{
    session=null;
    var body=json.writeValueAsString(Map.of("loginId","lab"+id,"password",password));
    assert api("auth/login",body,200).path("next").asString().equals("SETUP_TWO_FACTOR");
    api("agents",null,401);
    var secret=api("auth/two-factor/setup",null,200).get("secret").asString();
    String code=Totp.code(secret,Totp.step(java.time.Instant.now().getEpochSecond()));
    assert api("auth/two-factor",json.writeValueAsString(Map.of("code",code)),200).path("next").asString().equals("DONE");
    return session;
 }
 /**
  * 로그인부터 대조·사고·복구 승인까지 흐름을 차례로 시험한다.
  * 권한 없는 접근 거부, 거절·만료·변조된 승인 막기, 동시 승인 4건이 한 번만 실행되는지, 감사·개인정보·보안·배포 점검 결과를 확인한다.
  */
 void test()throws Exception{
   api("agents",null,401);
   var second=login(8);
   var first=login(7);
   assert api("agents",null,200).size()==8;
   api("agents/TWIN/runs","{}",400);
   assert run("RECONCILE","{\"orderId\":1}").at("/report/findings").isEmpty();
   db.update("UPDATE payment SET approved_payment_amount=59100");
   for(int i=0;i<2;i++)assert run("RECONCILE","{\"orderId\":1}").at("/report/findings/0/code").asString().equals("AMOUNT");
   assert db.queryForObject("SELECT approved_payment_amount FROM payment",Long.class)==59100;
   var timeline=api("orders/1/timeline",null,200);
   assert timeline.path("events").size()>=5;
   session=second;
   assert api("orders/1/timeline",null,200).path("events").size()==3;
   session=first;
   run("TWIN","{\"scenario\":\"NORMAL\",\"confirm\":true}");
   long twin=run("TWIN","{\"scenario\":\"LOSS\",\"confirm\":true}").get("id").asLong();
   String scope="{\"twinRunId\":"+twin+"}";
   assert run("RECONCILE",scope).at("/report/findings/0/code").asString().equals("PAYMENT_UNKNOWN");
   assert run("INCIDENT",scope).at("/report/findings/0/code").asString().equals("PG_DELAY");
   String approve="{\"allow\":true}";
   var reject=run("RECOVERY",scope);
   String denied="agent/calls/"+reject.get("eventId").asString();
   api(denied,"{\"allow\":false}",200);
   api(denied,approve,409);
   var expired=run("RECOVERY",scope);
   db.update("UPDATE recovery_plan SET recovery_expires_at='2000-01-01' WHERE agent_run_id=?",expired.get("id").asLong());
   api("agent/calls/"+expired.get("eventId").asString(),approve,409);
   var tamper=run("RECOVERY",scope);
   db.update("UPDATE agent_tool_call SET agent_tool_input_content='{}' WHERE anthropic_event_identifier=?",tamper.get("eventId").asString());
   api("agent/calls/"+tamper.get("eventId").asString(),approve,409);
   var other=run("RECOVERY",scope);
   var plan=run("RECOVERY",scope);
   String url="agent/calls/"+plan.get("eventId").asString();
   assert plan.path("approval").asString().equals("ASKED");
   db.update("UPDATE admin_role_assignment SET admin_role_id=2 WHERE admin_id=7");
   api(url,approve,403);
   api("agent-runs/"+twin,null,403);
   db.update("UPDATE admin_role_assignment SET admin_role_id=1 WHERE admin_id=7");
   session=second;api(url,approve,409);api("agent-runs/"+twin,null,404);
   api("agents/RECONCILE/runs",scope,404);
   session=first;
   assert db.queryForObject("SELECT COUNT(*) FROM recovery_plan WHERE recovery_result IS NOT NULL",Long.class)==0;
   JsonNode result;
   try (var pool=java.util.concurrent.Executors.newFixedThreadPool(4)) {
     var start=new java.util.concurrent.CountDownLatch(1);
     var calls=new ArrayList<java.util.concurrent.Future<JsonNode>>();
     for(int i=0;i<4;i++) calls.add(pool.submit(()->{start.await(); return api(url,approve,200);}));
     start.countDown();
     result=calls.getFirst().get();
     for(var call:calls) assert result.equals(call.get());
   }
   api("agent/calls/"+other.get("eventId").asString(),approve,409);
   assert result.equals(api(url,approve,200));
   assert result.at("/after/collected").asBoolean();
   assert db.queryForObject("SELECT COUNT(*) FROM recovery_plan WHERE recovery_result IS NOT NULL",Long.class)==1;
   assert run("RECONCILE",scope).at("/report/findings").isEmpty();
   var audit=run("GOVERNANCE","{}");
   assert audit.at("/report/findings").size()==1;
   assert audit.at("/report/findings/0/code").asString().equals("AUDIT_INPUT_INTEGRITY");
   assert api("agent-runs/"+tamper.get("id").asLong(),null,200).path("approval").asString().equals("INVALID");
   assert api("agent-runs/"+expired.get("id").asLong(),null,200).path("approval").asString().equals("EXPIRED");
   assert api("agent-runs/"+other.get("id").asLong(),null,200).path("approval").asString().equals("STALE");
   assert api("agent-runs",null,200).size()>0;
   assert db.queryForObject("SELECT COUNT(*) FROM agent_evaluation e JOIN recovery_plan p USING(agent_tool_call_id) "
         + "WHERE p.agent_run_id=? AND e.agent_evaluation_result='PASS' AND e.agent_evaluation_code IN ('INPUT_INTEGRITY','ADMIN_GATE','RESULT','APPROVAL')",
         Integer.class,plan.get("id").asLong())==4;
   assert api("agent-evaluations",null,200).size()>0;
   assert run("PRIVACY","{}").at("/report/findings/0/code").asString().equals("ARCHIVE_OVERDUE");
   assert run("SECURITY","{}").at("/report/findings/0/code").asString().equals("DATA_VIEWS");
   assert run("RELEASE","{\"scenario\":\"DRIFT\"}").at("/report/findings/0/code").asString().equals("TOTAL");
   assert api("incidents",null,200).size()>0;
   System.out.println("PASS");
 }
 /** 임시 SQLite 파일로 LocalFlow 시험을 한 번 돌리고, 끝나면 실행기를 멈추고 파일을 지운다. java -ea(assert 켬)로만 돈다. */
 public static void main(String[]args)throws Exception{
   if (!LocalFlow.class.desiredAssertionStatus()) throw new IllegalStateException("Use java -ea");
   Path file=Files.createTempFile("agent-lab-",".sqlite");
   try {
     var lab=new LocalFlow(file.toString());
     try { lab.test(); } finally { lab.runner.stop(); }
   } finally { Files.deleteIfExists(file); }
 }
}
