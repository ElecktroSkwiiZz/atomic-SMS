package com.jbatomic.sms;
import android.app.job.*;
public final class ScheduledSmsJob extends JobService {
    @Override public boolean onStartJob(JobParameters p){
        new Thread(()->{
            ScheduledStore.Entry entry=ScheduledStore.claim(this,p.getJobId());
            if(entry==null){jobFinished(p,ScheduledStore.pending(this,p.getJobId()));return;}
            String result="failed";
            try{
                if(Messages.role(this)&&Messages.sims(this).stream().anyMatch(s->s.getSubscriptionId()==entry.sub)){
                    Messages.send(this,entry.address,entry.body,entry.sub);result="requested";
                }
            }catch(Exception ignored){}
            ScheduledStore.finish(this,entry.id,result);jobFinished(p,false);
        },"scheduled-sms").start();return true;
    }
    @Override public boolean onStopJob(JobParameters p){return ScheduledStore.pending(this,p.getJobId());}
}
