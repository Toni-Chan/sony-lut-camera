package io.github.englandlobster.lutcamera;

import android.app.Activity;
import android.content.Intent;
import android.os.Handler;
import android.os.SystemClock;
import android.view.KeyEvent;
import android.view.WindowManager;

/** Diagnostic build (A7 II auto power-off): what the camera reports, every key
 * the app sees, and two switchable experiments. Logging only; with the options
 * at their defaults the app behaves as upstream. */
final class PowerDiagnostics {
    private PowerDiagnostics(){}
    /** Broadcast the Sony Android SDK samples use to switch auto power-off
     * (apo_info APO/NO or APO/NORMAL). Unverified on the A7 II. */
    static final String APO_ACTION="com.android.server.DAConnectionManagerService.apo",APO_INFO="apo_info",APO_NORMAL="APO/NORMAL";

    private static final String SETTINGS="com.sony.scalar.sysutil.didep.Settings";
    /** Last positive auto power-off time (s) the camera reported; what the exit restore sets again. */
    static volatile int lastApo=-1;
    /** Camera's auto power-off time in seconds, -1 when unavailable. Remembers positive values. */
    static int readApo(){
        try{int n=((Integer)Class.forName(SETTINGS).getMethod("getAutoPowerOffTime").invoke(null)).intValue();if(n>0)lastApo=n;return n;}
        catch(Throwable unavailable){return -1;}
    }
    static String apoText(){int n=readApo();return "auto_power_off="+(n<0?"unavailable":String.valueOf(n));}
    private static String supportedTimes(){
        try{return String.valueOf(Class.forName(SETTINGS).getMethod("getSupportedAutoPowerOffTimes").invoke(null));}
        catch(Throwable unavailable){return "unavailable";}
    }
    private static String why(Throwable error){
        Throwable cause=error.getCause()!=null?error.getCause():error;
        return cause.getClass().getSimpleName()+":"+cause.getMessage();
    }

    /** Right before the native exit (every path ends in SonyAppPolicy.requestNativeExit): give
     * the camera back its own auto power-off. Two steps, both logged: the APO/NORMAL broadcast
     * (the Sony SDK samples' switch) and the official setter Settings.setAutoPowerOffTime with
     * the value the camera last reported. The journal is flushed before the exit. */
    static void restoreOnExit(Activity activity,String reason){
        boolean on=activity.getSharedPreferences(SessionPolicy.OPTIONS,0).getBoolean(SessionPolicy.RESTORE_ON_EXIT,true);
        String state=apoText()+" supported="+supportedTimes()+" remembered="+lastApo;
        if(!on){SupportDiagnostics.event("apo_restore_on_exit_skipped","reason="+reason+" setting=off "+state);SupportDiagnostics.flushPending();return;}
        boolean sent=false;
        try{activity.sendBroadcast(new Intent(APO_ACTION).putExtra(APO_INFO,APO_NORMAL));sent=true;}
        catch(Throwable error){SupportDiagnostics.event("apo_restore_on_exit_failed","reason="+reason+" stage=broadcast error="+why(error));}
        if(sent)SupportDiagnostics.event("apo_restore_on_exit","reason="+reason+" info="+APO_NORMAL+" "+state);
        int value=lastApo;
        if(value>0){
            try{Class.forName(SETTINGS).getMethod("setAutoPowerOffTime",int.class).invoke(null,Integer.valueOf(value));
                SupportDiagnostics.event("apo_set_time","reason="+reason+" value="+value+" now="+readApo());}
            catch(Throwable error){SupportDiagnostics.event("apo_restore_on_exit_failed","reason="+reason+" stage=set_time value="+value+" error="+why(error));}
        }else SupportDiagnostics.event("apo_set_time_skipped","reason="+reason+" no_positive_value "+state);
        SupportDiagnostics.flushPending();
        // What happens to the process afterwards (kill or post-exit samples) is ExitProcess's job.
    }
    static volatile android.content.Context appContext;
    static String batteryText(){return batteryText(appContext);}
    /** Battery level from the sticky broadcast, as "battery=NN%/mV"; "unavailable" when the camera sends none. */
    static String batteryText(android.content.Context context){
        try{
            if(context==null)return "battery=unavailable";
            Intent b=context.getApplicationContext().registerReceiver(null,new android.content.IntentFilter(Intent.ACTION_BATTERY_CHANGED));
            if(b==null)return "battery=unavailable";
            int level=b.getIntExtra("level",-1),scale=b.getIntExtra("scale",-1);
            return "battery="+(level<0||scale<=0?"unknown":(level*100/scale)+"%")+"/"+b.getIntExtra("voltage",-1)+"mV plugged="+b.getIntExtra("plugged",-1);
        }catch(Throwable unavailable){return "battery=unavailable";}
    }

    /** APO experiment: tell the camera auto power-off is normal. No-op when off. */
    static void apo(Activity activity,boolean enabled,String screen){
        if(!enabled)return;
        try{
            activity.sendBroadcast(new Intent(APO_ACTION).putExtra(APO_INFO,APO_NORMAL));
            SupportDiagnostics.event("apo_broadcast","info="+APO_NORMAL+" screen="+screen);
        }catch(Throwable error){
            SupportDiagnostics.event("apo_broadcast_failed","screen="+screen+" error="+error.getClass().getSimpleName());
        }
    }

    /** Screen-on flag experiment: logs the state either way so a report shows it. */
    static void keepScreen(Activity activity,boolean keep,String screen){
        try{
            if(keep)activity.getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
            else activity.getWindow().clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
            int flags=activity.getWindow().getAttributes().flags;
            SupportDiagnostics.event("keep_screen_on","state="+keep+" flag="+((flags&WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)!=0)+" screen="+screen);
        }catch(Throwable error){
            SupportDiagnostics.event("keep_screen_on_failed","screen="+screen+" error="+error.getClass().getSimpleName());
        }
    }

    private static final SessionPolicy.KeyThrottle THROTTLE=new SessionPolicy.KeyThrottle();
    /** One line per key event the activity is given (UI thread). Dial spins and
     * auto-repeat are folded; MENU, shutter stages (516/517/518), trash etc. are not. */
    static void key(String screen,KeyEvent e){
        try{
            boolean dial=UiKeys.dial(e)!=0||UiKeys.rotary(e)!=null;
            int folded=THROTTLE.admit(SystemClock.uptimeMillis(),dial||e.getRepeatCount()>0);
            if(folded<0)return;
            SupportDiagnostics.event("key","screen="+screen+" key="+e.getKeyCode()+" scan="+e.getScanCode()
                +" action="+(e.getAction()==KeyEvent.ACTION_DOWN?"down":e.getAction()==KeyEvent.ACTION_UP?"up":String.valueOf(e.getAction()))
                +(e.getRepeatCount()>0?" repeat="+e.getRepeatCount():"")+(folded>0?" folded="+folded:""));
        }catch(Throwable ignored){/* logging must not affect the key */}
    }

    /** While a screen is in front: the camera's auto power-off setting every
     * TICK_MS, with the time since the previous sample. A gap far above TICK_MS
     * means the system was suspended in between. */
    static final class Ticker implements Runnable {
        private final Handler ui;private final String screen;private long last;private boolean running;
        Ticker(Handler ui,String screen){this.ui=ui;this.screen=screen;}
        void start(){
            if(running)return;running=true;last=SystemClock.uptimeMillis();
            SupportDiagnostics.event("apo_tick","screen="+screen+" "+apoText()+" start=1 "+batteryText());
            ui.postDelayed(this,SessionPolicy.TICK_MS);
        }
        void stop(){running=false;ui.removeCallbacks(this);}
        public void run(){
            if(!running)return;long now=SystemClock.uptimeMillis();
            SupportDiagnostics.event("apo_tick","screen="+screen+" "+apoText()+" dt_ms="+(now-last));
            last=now;ui.postDelayed(this,SessionPolicy.TICK_MS);
        }
    }
}
