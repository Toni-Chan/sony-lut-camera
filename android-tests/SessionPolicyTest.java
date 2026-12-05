package io.github.englandlobster.lutcamera;

public final class SessionPolicyTest {
    private static void require(boolean ok,String message){if(!ok)throw new AssertionError(message);}
    public static void main(String[] args){
        require(SessionPolicy.idleMinutes(-1)==0&&SessionPolicy.idleMinutes(7)==0&&SessionPolicy.idleMinutes(3)==3,"unknown idle setting is off");
        require(SessionPolicy.nextIdle(0)==1&&SessionPolicy.nextIdle(1)==3&&SessionPolicy.nextIdle(3)==0,"idle cycles off -> 1 -> 3 -> off");
        require(SessionPolicy.idleMillis(0)==0&&SessionPolicy.idleMillis(1)==60000L&&SessionPolicy.idleMillis(3)==180000L,"idle millis");
        require(SessionPolicy.idleLabel(0).equals("关")&&SessionPolicy.idleLabel(3).equals("3 分钟"),"idle labels");
        require(SessionPolicy.apoLabel(true).equals("APO/NORMAL")&&SessionPolicy.apoLabel(false).equals("关")&&SessionPolicy.keepLabel(true).equals("开"),"experiment labels");
        SessionPolicy.Idle idle=new SessionPolicy.Idle(180000L,1000L);
        require(!idle.due(180999L)&&idle.remaining(180999L)==1,"not due before timeout");
        require(idle.due(181000L),"due at timeout");
        idle.touch(100000L);require(!idle.due(181000L)&&idle.remaining(181000L)==99000L,"activity re-arms");
        SessionPolicy.Idle off=new SessionPolicy.Idle(0,0);require(!off.enabled()&&!off.due(Long.MAX_VALUE),"off never exits");
        SessionPolicy.KeyThrottle t=new SessionPolicy.KeyThrottle();
        require(t.admit(0,false)==0&&t.admit(1,false)==0,"ordinary keys always log");
        require(t.admit(100,true)==0,"first dial click logs");
        require(t.admit(200,true)==-1&&t.admit(900,true)==-1,"dial clicks within a second fold");
        require(t.admit(1100,true)==2,"next line carries the folded count");
        require(t.admit(1200,true)==-1&&t.admit(2100,true)==1,"count restarts");
        System.out.println("SessionPolicyTest PASS: idle options, re-arm, experiment labels, key throttle");
    }
}
