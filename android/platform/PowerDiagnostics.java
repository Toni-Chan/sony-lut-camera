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
            SupportDiagnostics.event("apo_tick","screen="+screen+" "+SupportDiagnostics.powerSettings()+" start=1");
            ui.postDelayed(this,SessionPolicy.TICK_MS);
        }
        void stop(){running=false;ui.removeCallbacks(this);}
        public void run(){
            if(!running)return;long now=SystemClock.uptimeMillis();
            SupportDiagnostics.event("apo_tick","screen="+screen+" "+SupportDiagnostics.powerSettings()+" dt_ms="+(now-last));
            last=now;ui.postDelayed(this,SessionPolicy.TICK_MS);
        }
    }
}
