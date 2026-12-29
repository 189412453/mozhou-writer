package cn.mozhou.writer;

/** Immutable book counters; the notification never reads a mutating book JSON. */
public final class LiveProgress {
    public final String id,title,status,step;
    public final int completed,total,calls,budget;
    public final long tokens;public final boolean reviewing;
    public LiveProgress(String id,String title,String status,String step,int completed,int total,int calls,int budget,long tokens){
        this(id,title,status,step,completed,total,calls,budget,tokens,false);
    }
    public LiveProgress(String id,String title,String status,String step,int completed,int total,int calls,int budget,long tokens,boolean reviewing){
        this.reviewing=reviewing;this.id=id;this.title=title;this.status=status;this.step=step;this.completed=completed;this.total=total;this.calls=calls;this.budget=budget;this.tokens=tokens;
    }
    public String summary(String phase,long elapsed,int text,int thinking,boolean requestActive,String root){
        return status+" · "+step+(phase.isEmpty()?"":"\n"+phase)+
            (requestActive?"\n本次请求 "+elapsed+" 秒 · 收到文本 "+text+" / 思考 "+thinking+" 字符":"")+
            "\n"+(reviewing?"复审进度 ":"完成 ")+completed+" / "+total+(reviewing?" 步 · API ":" 章 · API ")+calls+" / "+budget+" 次 · 已回报 "+tokens+" Token"+
            "\n"+root;
    }
}
