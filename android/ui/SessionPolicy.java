package io.github.englandlobster.lutcamera;

/** Idle auto-exit and the power-save experiment options, without Android types
 * for host tests. Diagnostic build: every default is the upstream behaviour
 * (no idle exit, no APO broadcast, screen kept on). */
final class SessionPolicy {
    private SessionPolicy(){}
    static final String OPTIONS="capture_options",IDLE_EXIT="idle_exit_minutes",APO_EXPERIMENT="apo_experiment",KEEP_SCREEN_ON="keep_screen_on",
        RESTORE_ON_EXIT="apo_restore_on_exit",EXIT_KILL="exit_kill_method";
    /** What to do with the app process once Sony has been told to finish it. */
    static final String KILL_OFF="off",KILL_DELAYED="delayed",KILL_NOW="now";
    /** Delayed method: finish the activity at KILL_FINISH_MS, kill at KILL_DELAY_MS. */
    static final long KILL_FINISH_MS=1500,KILL_DELAY_MS=2200;
    static String killMethod(String stored){return KILL_OFF.equals(stored)||KILL_NOW.equals(stored)?stored:KILL_DELAYED;}
    static String nextKill(String stored){String m=killMethod(stored);return m.equals(KILL_OFF)?KILL_DELAYED:m.equals(KILL_DELAYED)?KILL_NOW:KILL_OFF;}
    static String killLabel(String stored){String m=killMethod(stored);return m.equals(KILL_OFF)?"关":m.equals(KILL_NOW)?"立即结束":"延迟结束";}
    /** Seconds after the exit at which auto_power_off is sampled while the process is kept alive. */
    static final int[] POST_EXIT_SECONDS={3,10,30,60};
    static final int IDLE_DEFAULT=0;
    /** Unsafe moment (a write, the history, a list): look again this soon. */
    static final long IDLE_RECHECK_MS=5000;
    /** Period of the auto_power_off sample while a screen is in front. */
    static final long TICK_MS=5000;
    /** Dial spins log at most one line per this long, with a count of the rest. */
    static final long DIAL_LOG_MS=1000;

    /** Off, 1 or 3 minutes; anything else is off. */
    static int idleMinutes(int stored){return stored==1||stored==3?stored:IDLE_DEFAULT;}
    static int nextIdle(int minutes){minutes=idleMinutes(minutes);return minutes==0?1:minutes==1?3:0;}
    static long idleMillis(int minutes){return idleMinutes(minutes)*60000L;}
    static String idleLabel(int minutes){minutes=idleMinutes(minutes);return minutes==0?"关":minutes+" 分钟";}

    static String apoLabel(boolean on){return on?"APO/NORMAL":"关";}
    static String keepLabel(boolean on){return on?"开":"关";}

    /** Inactivity deadline, re-armed by every key and shot. */
    static final class Idle {
        private final long timeout;
        private long last;
        Idle(long timeout,long now){this.timeout=Math.max(0,timeout);last=now;}
        boolean enabled(){return timeout>0;}
        void touch(long now){last=now;}
        long remaining(long now){return Math.max(0,last+timeout-now);}
        boolean due(long now){return enabled()&&now-last>=timeout;}
    }

    /** Key-log throttle: every ordinary press is logged; auto-repeat and dial
     * spins are folded into one line per DIAL_LOG_MS carrying the count. */
    static final class KeyThrottle {
        private long lastDial=Long.MIN_VALUE;private int folded;
        /** -1: do not log; otherwise how many events were folded into this line. */
        synchronized int admit(long now,boolean dialOrRepeat){
            if(!dialOrRepeat)return 0;
            if(lastDial==Long.MIN_VALUE||now-lastDial>=DIAL_LOG_MS){int n=folded;folded=0;lastDial=now;return n;}
            folded++;return -1;
        }
    }
}
