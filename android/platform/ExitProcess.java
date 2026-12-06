package io.github.englandlobster.lutcamera;

import android.app.Activity;
import android.content.Context;
import android.content.SharedPreferences;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;

/** Diagnostic build (A7 II auto power-off): what happens to the library process after
 * DAConnectionManager.finish(). The apo2 report showed the process alive, auto_power_off
 * reading 0 and no SUSPEND for ten minutes, so the framework may still see the app as running.
 * Methods (setting 退出后结束进程): off = keep the process and sample the setting at
 * 3/10/30/60 s; delayed = finish the activity at 1.5 s, kill at 2.2 s; now = kill at once.
 * Before any kill the journal is flushed and closed and the exit record is committed to
 * SharedPreferences, so the next start can say what happened. No service, no wake lock. */
final class ExitProcess {
    private ExitProcess(){}
    private static final String STATE="exit_state";
    private static final Handler ui=new Handler(Looper.getMainLooper());
    private static int generation;
    private static long startedAt;
    private static String scheduledMethod="";

    static String method(Context context){
        return SessionPolicy.killMethod(context.getSharedPreferences(SessionPolicy.OPTIONS,0).getString(SessionPolicy.EXIT_KILL,null));
    }

    /** Called once finish() returned. Never throws: the native exit already succeeded. */
    static void afterNativeExit(final Activity activity,String reason){
        try{
            final String method=method(activity);
            final int mine=++generation;
            startedAt=SystemClock.elapsedRealtime();scheduledMethod=method;
            int apo=PowerDiagnostics.readApo();
            String battery=PowerDiagnostics.batteryText(activity);
            activity.getSharedPreferences(STATE,0).edit().clear().putBoolean("armed",true).putString("method",method).putString("reason",reason)
                .putString("boot",String.valueOf(SupportDiagnostics.bootId())).putLong("up",startedAt).putInt("apo",apo).putString("battery",battery).commit();
            SupportDiagnostics.event("exit_kill_scheduled","method="+method+" reason="+reason+" finish_ms="+(method.equals(SessionPolicy.KILL_DELAYED)?SessionPolicy.KILL_FINISH_MS:0)
                +" kill_ms="+(method.equals(SessionPolicy.KILL_DELAYED)?SessionPolicy.KILL_DELAY_MS:method.equals(SessionPolicy.KILL_NOW)?0:-1)+" auto_power_off="+apo+" "+battery);
            SupportDiagnostics.flushPending();
            if(method.equals(SessionPolicy.KILL_NOW)){kill(activity,mine,"now");return;}
            if(method.equals(SessionPolicy.KILL_DELAYED)){
                sample(activity,mine,1000);
                ui.postDelayed(new Runnable(){public void run(){
                    if(mine!=generation)return;
                    if(!safe(activity,"finish")){return;}
                    SupportDiagnostics.event("exit_kill_finish","real_ms="+(SystemClock.elapsedRealtime()-startedAt));
                    try{activity.finish();}catch(Throwable error){SupportDiagnostics.event("exit_kill_finish_failed",error.getClass().getSimpleName());}
                }},SessionPolicy.KILL_FINISH_MS);
                ui.postDelayed(new Runnable(){public void run(){kill(activity,mine,"delayed");}},SessionPolicy.KILL_DELAY_MS);
                return;
            }
            for(int seconds:SessionPolicy.POST_EXIT_SECONDS)sample(activity,mine,seconds*1000L);
        }catch(Throwable error){
            try{SupportDiagnostics.event("exit_kill_failed","stage=schedule error="+error.getClass().getSimpleName()+":"+error.getMessage());}catch(Throwable ignored){}
        }
    }

    private static void sample(final Activity activity,final int mine,final long afterMs){
        ui.postDelayed(new Runnable(){public void run(){
            if(mine!=generation)return;
            long real=SystemClock.elapsedRealtime()-startedAt;
            SupportDiagnostics.event("apo_post_exit","after_s="+(afterMs/1000)+" real_s="+(real/1000)+" "+PowerDiagnostics.apoText()+" "+PowerDiagnostics.batteryText(activity));
        }},afterMs);
    }

    /** Nothing may be mid-write when the process dies: the library idle, no capture session record open. */
    private static boolean safe(Activity activity,String stage){
        boolean ok=true;
        try{if(activity instanceof LibraryActivity)ok=((LibraryActivity)activity).exitKillSafe();}catch(Throwable error){ok=false;}
        if(!ok)SupportDiagnostics.event("exit_kill_skipped","stage="+stage+" reason=unsafe");
        return ok;
    }

    private static void kill(Activity activity,int mine,String method){
        if(mine!=generation)return;
        try{
            if(!safe(activity,"kill"))return;
            SupportDiagnostics.event("exit_kill_fire","method="+method+" real_ms="+(SystemClock.elapsedRealtime()-startedAt)+" "+PowerDiagnostics.apoText());
            activity.getSharedPreferences(STATE,0).edit().putBoolean("killed",true).commit();
            SupportDiagnostics.flushPending();
            SupportDiagnostics.close();
            android.os.Process.killProcess(android.os.Process.myPid());
        }catch(Throwable error){
            try{SupportDiagnostics.event("exit_kill_failed","stage=kill error="+error.getClass().getSimpleName()+":"+error.getMessage());}catch(Throwable ignored){}
        }
    }

    /** LibraryActivity.onResume: the user is back. Cancel a pending kill and, when the process
     * survived the exit (method off), report how the stay outside went. */
    static void onResume(Context context){
        try{
            SharedPreferences p=context.getSharedPreferences(STATE,0);
            if(!p.getBoolean("armed",false))return;
            generation++;
            SupportDiagnostics.event("reopen_after_exit",describe(p,"same_process=true"));
            p.edit().putBoolean("armed",false).commit();
        }catch(Throwable ignored){/* diagnostics only */}
    }

    /** First lines of a fresh UI process: what the previous exit was and what we know about it. */
    static void reportPrevious(Context context){
        try{
            SharedPreferences p=context.getSharedPreferences(STATE,0);
            if(!p.getBoolean("armed",false)){SupportDiagnostics.event("previous_exit","none_recorded");return;}
            SupportDiagnostics.event("previous_exit",describe(p,"same_process=false"));
            p.edit().putBoolean("armed",false).commit();
        }catch(Throwable ignored){/* diagnostics only */}
    }

    private static String describe(SharedPreferences p,String extra){
        boolean sameBoot=String.valueOf(SupportDiagnostics.bootId()).equals(p.getString("boot",""));
        long up=p.getLong("up",0),now=SystemClock.elapsedRealtime();
        StringBuilder out=new StringBuilder("method="+p.getString("method","?")+" reason="+p.getString("reason","?")+" "+extra+" same_boot="+sameBoot);
        out.append(sameBoot?" since_exit_ms="+(now-up):" since_exit_ms=unknown");
        out.append(" kill_fired=").append(p.getBoolean("killed",false)).append(" apo_at_exit=").append(p.getInt("apo",-1)).append(' ').append(p.getString("battery","battery=?"));
        out.append(' ').append(PowerDiagnostics.batteryText());
        for(String name:new String[]{"system_suspend","system_resume","screen_off","screen_on"}){
            int n=p.getInt(name+"_n",0);
            out.append(' ').append(name).append('=').append(n==0?"none":n+"@+"+(sameBoot?(p.getLong(name+"_first",0)-up)+"ms":"?"));
        }
        out.append(" broadcasts_seen_only_while_process_alive=true");
        return out.toString();
    }

    /** A power broadcast reached the UI process after an exit was recorded (only possible while it lives). */
    static void noteBroadcast(Context context,String name){
        try{
            if(!"UI".equals(SupportDiagnostics.role()))return;
            SharedPreferences p=context.getApplicationContext().getSharedPreferences(STATE,0);
            if(!p.getBoolean("armed",false))return;
            SharedPreferences.Editor e=p.edit().putInt(name+"_n",p.getInt(name+"_n",0)+1);
            if(!p.contains(name+"_first"))e.putLong(name+"_first",SystemClock.elapsedRealtime());
            e.commit();
        }catch(Throwable ignored){/* diagnostics only */}
    }
}
