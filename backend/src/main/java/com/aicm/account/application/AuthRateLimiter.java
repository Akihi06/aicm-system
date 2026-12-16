package com.aicm.account.application;

import java.time.Clock;
import java.time.Instant;
import java.util.concurrent.ConcurrentHashMap;
import org.springframework.stereotype.Component;

@Component
public class AuthRateLimiter {
    private static final int MAX_FAILURES=5; private static final long WINDOW_SECONDS=15*60;
    private final ConcurrentHashMap<String,Attempt> attempts=new ConcurrentHashMap<>(); private final Clock clock=Clock.systemUTC();
    public void check(String flow,String username,String address){String key=key(flow,username,address);Attempt a=attempts.get(key);Instant now=clock.instant();if(a!=null&&a.blockedUntil!=null&&a.blockedUntil.isAfter(now))throw new AuthenticationRateLimitException(switch (flow) {
            case "RECOVERY" -> "恢复尝试过多，请15分钟后重试";
            case "SEND_EMAIL", "REGISTER_EMAIL" -> "验证码请求过多，请15分钟后重试";
            case "BIND" -> "密码验证尝试过多，请15分钟后重试";
            default -> "登录尝试过多，请15分钟后重试";
        });if(a!=null&&a.windowStart.plusSeconds(WINDOW_SECONDS).isBefore(now))attempts.remove(key,a);}
    public void failure(String flow,String username,String address){String key=key(flow,username,address);Instant now=clock.instant();attempts.compute(key,(k,a)->{if(a==null||a.windowStart.plusSeconds(WINDOW_SECONDS).isBefore(now))a=new Attempt(now,0,null);int failures=a.failures+1;return new Attempt(a.windowStart,failures,failures>=MAX_FAILURES?now.plusSeconds(WINDOW_SECONDS):null);});}
    public void success(String flow,String username,String address){attempts.remove(key(flow,username,address));}
    private static String key(String f,String u,String a){return f+'|'+(u==null?"":u.trim().toLowerCase())+'|'+(a==null?"unknown":a);}
    private record Attempt(Instant windowStart,int failures,Instant blockedUntil){}
}
