package org.a52.optimizer;
final class SamplingPlan {
 static final long INTERVAL_MS=2000, DURATION_MS=90000;
 private final long deadline; private long next;
 SamplingPlan(long start) { next=start; deadline=start+DURATION_MS; }
 long nextAt(){return next;} long deadline(){return deadline;}
 long remaining(long now){return Math.max(0,deadline-now);}
 boolean expired(long now){return now>=deadline;}
 long lateness(long now){return Math.max(0,now-next);}
 int advance(long now){long candidate=next+INTERVAL_MS; int missed=0;
 long bounded=Math.min(now,deadline-1);
 if(candidate<=bounded){missed=(int)((bounded-candidate)/INTERVAL_MS+1); candidate+=missed*INTERVAL_MS;}
 next=Math.min(candidate,deadline); return missed;}
}
