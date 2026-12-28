package cn.mozhou.writer;

import java.io.*;
import org.json.*;

/** Real-size streams are generated lazily, so the regression tests do not allocate the wire body. */
public final class StreamLimitsTest {
    static int assertions;
    static void check(boolean yes,String message){assertions++;if(!yes)throw new AssertionError(message);}
    static String repeat(String text,int count){StringBuilder s=new StringBuilder();for(int i=0;i<count;i++)s.append(text);return s.toString();}
    static class Repeated extends InputStream {
        final byte[] prefix,packet,suffix;final int count;int stage,pos,iteration;boolean closed;long delivered;
        Repeated(String prefix,String packet,int count,String suffix)throws Exception{this.prefix=prefix.getBytes("UTF-8");this.packet=packet.getBytes("UTF-8");this.count=count;this.suffix=suffix.getBytes("UTF-8");}
        public int read()throws IOException{byte[] one=new byte[1];return read(one,0,1)<0?-1:one[0]&255;}
        public int read(byte[] dest,int off,int length)throws IOException{
            if(length==0)return 0;
            while(stage<3){byte[] data=stage==0?prefix:stage==1?packet:suffix;
                if(pos==data.length){pos=0;if(stage==1&&++iteration<count)continue;stage++;continue;}
                if(stage==1&&count==0){stage++;pos=0;continue;}
                int n=Math.min(length,data.length-pos);System.arraycopy(data,pos,dest,off,n);pos+=n;delivered+=n;return n;
            }
            return -1;
        }
        public void close(){closed=true;}
    }
    static Api.Failure failure(InputStream input,boolean protocol,String expected)throws Exception{
        try{StreamReply.read(input,null,()->{});throw new AssertionError("oversized stream must fail");}
        catch(Api.Failure f){check(f.streamOverflow==protocol&&f.retryable==protocol,"protocol overflow is distinct from actual output overflow");check(f.getMessage().contains(expected),"specific overflow reason: "+expected);return f;}
    }
    static String stop()throws Exception{return StreamingRuntimeTest.event(StreamingRuntimeTest.chunk(null,null,"stop"))+"data: [DONE]\n\n";}
    public static void main(String[] args)throws Exception{
        JSONObject envelope=StreamingRuntimeTest.chunk("文",null,null).put("id",repeat("metadata-",120)).put("model","test-model");
        String packet=StreamingRuntimeTest.event(envelope),prefix=StreamingRuntimeTest.event(StreamingRuntimeTest.chunk("{\"text\":\"",null,null));
        String suffix=StreamingRuntimeTest.event(StreamingRuntimeTest.chunk("\"}",null,null))+stop();
        Repeated input=new Repeated(prefix,packet,9000,suffix);int[] counts={0,0,0};
        StreamReply reply=StreamReply.read(input,(text,thinking)->{counts[0]=text;counts[1]=thinking;counts[2]++;},()->{});
        check(input.delivered>4L*1024*1024,"fixture exceeds old aggregate 4MB threshold");
        check(new JSONObject(reply.text.toString()).getString("text").equals(repeat("文",9000)),"large protocol with normal chapter preserves exact novel text");
        check(counts[0]==reply.text.length()&&counts[1]==0&&counts[2]<10000,"progress counts actual text, not metadata or wire size");
        check(reply.finish.equals("stop")&&input.closed,"complete stream accepted and closed");
        String reasoning=StreamingRuntimeTest.event(StreamingRuntimeTest.chunk(null,"想",null).put("id",repeat("meta-",180)));
        input=new Repeated("",reasoning,6000,StreamingRuntimeTest.event(StreamingRuntimeTest.chunk("{\"text\":\"完成\"}",null,null))+stop());
        counts[0]=0;counts[1]=0;reply=StreamReply.read(input,(text,thinking)->{counts[0]=text;counts[1]=thinking;},()->{});
        check(input.delivered>4L*1024*1024&&counts[1]==6000,"reasoning packet metadata may exceed old wire limit while reporting real reasoning count");
        check(reply.text.toString().equals("{\"text\":\"完成\"}"),"reasoning never becomes novel text");
        input=new Repeated("",":"+repeat("h",4096)+"\n\n",1500,StreamingRuntimeTest.event(StreamingRuntimeTest.chunk("正常",null,null))+stop());
        reply=StreamReply.read(input,null,()->{});check(input.delivered>4L*1024*1024&&reply.text.toString().equals("正常"),"heartbeats above old limit do not consume text allowance");
        String crlf=StreamingRuntimeTest.event(StreamingRuntimeTest.chunk("含中文与🌙",null,null))+stop();
        reply=StreamReply.read(new ByteArrayInputStream(crlf.replace("\n","\r\n").getBytes("UTF-8")),null,()->{});
        check(reply.text.toString().equals("含中文与🌙"),"CRLF and UTF-8 preserve characters");
        reply=StreamReply.read(new ByteArrayInputStream(crlf.replace('\n','\r').getBytes("UTF-8")),null,()->{});
        check(reply.text.toString().equals("含中文与🌙"),"CR-only SSE framing supported");
        input=new Repeated("","x",StreamReply.MAX_LINE_CHARS+20,"");
        failure(input,true,"单行");check(input.closed&&input.delivered<=StreamReply.MAX_LINE_CHARS+8192,"line limit enforced before unbounded readLine allocation");
        String part="data: "+repeat(" ",StreamReply.MAX_LINE_CHARS-20)+"\n";
        input=new Repeated("",part,6,"\n");failure(input,true,"单事件");check(input.closed,"multiline event failure closes connection input");
        input=new Repeated("",":"+repeat("h",8190)+"\n",9000,stop());
        failure(input,true,"累计协议");check(input.delivered<=StreamReply.MAX_WIRE_CHARS+8192,"cumulative protocol cap remains finite");
        input=new Repeated("",StreamingRuntimeTest.event(StreamingRuntimeTest.chunk(repeat("文",65536),null,null)),17,stop());
        failure(input,false,"正文");check(input.closed,"excess actual text closes stream without recoverable protocol flag");
        input=new Repeated("",StreamingRuntimeTest.event(StreamingRuntimeTest.chunk(null,repeat("想",65536),null)),65,stop());
        failure(input,false,"思考");check(input.closed,"excess actual reasoning is bounded without retaining its content");
        int[] checks={0};input=new Repeated("","x",StreamReply.MAX_LINE_CHARS,"");final Repeated cancelled=input;
        try{StreamReply.read(cancelled,null,()->{if(++checks[0]==4)throw new InterruptedException("pause");});throw new AssertionError("must pause");}
        catch(InterruptedException e){check(cancelled.closed&&cancelled.delivered<StreamReply.MAX_LINE_CHARS,"cancellation checked within a long unterminated line");}
        Api.Mode mode=new Api.Mode();Api.Failure limit=Api.Failure.streamLimit("test protocol cap");
        check(mode.adapt(limit)&&!mode.streaming&&mode.structured,"protocol cap switches only stream format");
        check(!mode.adapt(limit),"compatibility mode does not claim repeated adaptation");
        check(!new Api.Mode().adapt(new Api.Failure("actual text too large",false)),"actual output limit never triggers protocol fallback");
        check(!new Api.Mode().adapt(new Api.Failure("HTTP 401",false)),"authentication failure never changes response mode");
        System.out.println("PASS: "+assertions+" stream limit assertions; wire overhead above 4MB, exact text, real progress, bounded lines/events/output, cancellation and fallback classification. No real API used.");
    }
}
