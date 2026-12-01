package com.jbatomic.sms;
import android.app.job.*;
public final class TrashJob extends JobService {
    private Thread worker;
    @Override public boolean onStartJob(JobParameters p){worker=new Thread(()->{TrashStore.purgeExpired(this);jobFinished(p,false);},"trash-retention");worker.start();return true;}
    @Override public boolean onStopJob(JobParameters p){if(worker!=null)worker.interrupt();return true;}
}