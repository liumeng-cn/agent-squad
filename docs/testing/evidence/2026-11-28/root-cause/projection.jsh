import java.util.*;
import java.time.*;
import io.agentscope.core.agent.*;
import io.agentscope.core.session.*;
import io.agentscope.core.util.*;
import io.agentscope.harness.agent.session.*;
import com.agentsquad.squad.v2.converter.*;
import static org.mockito.Mockito.*;
SessionEvent event(long seq, String kind, Map<String,Object> data) { return new SessionEvent(1,"e-"+seq,seq,seq*1000,kind,"run","turn",true,JsonUtils.getJsonCodec().toJson(data)); }
var ctx=RuntimeContext.builder().userId("probe").sessionId("probe").build();
var log=new InMemorySessionLogStore().open(new SessionKey("probe","probe","probe"),ctx);
var writer=log.acquire("probe-writer",Duration.ofMinutes(1));
log.commit(writer,"before",0,List.of(event(1,"run/start",Map.of()),event(2,"request/prepared",Map.of("purpose","REASONING","modelCallId","model")),event(3,"model/chunk",Map.of("purpose","REASONING","modelCallId","model","chunk",Map.of("content",List.of(Map.of("type","text","text","已显示的正文")))))));
var session=mock(AgentSession.class);
when(session.log()).thenReturn(log);
var converter=new ChatSessionConverter();
var before=converter.snapshot(session,"probe");
System.out.println("before_output: messageCount="+before.getMessages().size()+", content="+before.getMessages().getFirst().getContent());
String notice="I noticed that you have interrupted me. What can I do for you?";
var output=Map.<String,Object>of("status","incomplete","message",Map.of("id","interrupt-notice","name","Squad","role","ASSISTANT","content",List.of(Map.of("type","text","text",notice))));
log.commit(writer,"after",3,List.of(event(4,"turn/output",output),event(5,"run/end",Map.of("status","interrupted"))));
var after=converter.snapshot(session,"probe");
System.out.println("after_output: messageCount="+after.getMessages().size()+", status="+after.getMessages().getFirst().getStatus()+", keepsOriginalText="+after.getMessages().getFirst().getContent().contains("已显示的正文")+", isInterruptNotice="+after.getMessages().getFirst().getContent().equals(notice));
System.out.println("original_chunk_still_in_log="+java.util.stream.StreamSupport.stream(log.scan(0,log.head().seq()).spliterator(),false).anyMatch(e->e.type().equals("model/chunk")));
System.out.println("run_end_finishedAt="+after.getMessages().getFirst().getFinishedAt());
log.commit(writer,"cancelled",5,List.of(event(6,"turn/cancelled",Map.of("status","cancelled"))));
System.out.println("after_turn_cancelled_finishedAt="+converter.snapshot(session,"probe").getMessages().getFirst().getFinishedAt());
log.release(writer);
/exit
