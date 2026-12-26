package org.unione.app;

import java.io.*;
import java.net.*;
import java.nio.charset.StandardCharsets;
import java.security.*;
import java.util.*;
import javax.net.ssl.HttpsURLConnection;
import org.json.JSONObject;

/** Public native client. Only the school's protected account resource may map a bearer to a rollcall UID. */
final class AttendanceOAuth {
    static final String CALLBACK = "org.unione.app:/attendance/oauth";
    static final long WINDOW = 300_000L;
    private static final SecureRandom RANDOM = new SecureRandom();

    record Config(String client, String authorize, String token, String account, String scope, String uidField) {
        boolean enabled() {
            return client.matches("[A-Za-z0-9._:-]{1,200}") && endpoint(authorize) && endpoint(token)
                && endpoint(account) && !scope.isBlank() && (uidField.isEmpty() || uidField.matches("[A-Za-z0-9_]+"));
        }

        private static boolean endpoint(String value) {
            try {
                URI uri = URI.create(value);
                String host = uri.getHost();
                return "https".equals(uri.getScheme()) && host != null && host.endsWith(".usst.edu.cn")
                    && uri.getRawUserInfo() == null && uri.getRawFragment() == null
                    && uri.getRawQuery() == null
                    && (uri.getPort() == -1 || uri.getPort() == 443
                        || (uri.getPort() == 8600 && "1906.usst.edu.cn".equals(host)));
            } catch (IllegalArgumentException invalid) {
                return false;
            }
        }
    }

    static boolean sameAccount(long oauthUid, long campusUid) {
        return oauthUid > 0 && oauthUid == campusUid;
    }

    interface Transport {
        JSONObject request(String endpoint, String form, String bearer) throws Exception;
    }

    private static String random() {
        byte[] bytes = new byte[32];
        RANDOM.nextBytes(bytes);
        return Base64.getUrlEncoder().withoutPadding().encodeToString(bytes);
    }

    static String challenge(String verifier) throws GeneralSecurityException {
        byte[] digest = MessageDigest.getInstance("SHA-256").digest(verifier.getBytes(StandardCharsets.US_ASCII));
        return Base64.getUrlEncoder().withoutPadding().encodeToString(digest);
    }

    private static String encode(String value) throws IOException {
        return URLEncoder.encode(value, "UTF-8");
    }

    static final class Attempt {
        private final Config config;
        private final String verifier = random();
        private final String state = random();
        private final long started;
        private boolean consumed;

        Attempt(Config config, long now) {
            if (!config.enabled()) throw new IllegalArgumentException();
            this.config = config;
            started = now;
        }

        String authorizationUrl() throws Exception {
            return config.authorize + "?response_type=code&client_id=" + encode(config.client)
                + "&scope=" + encode(config.scope) + "&redirect_uri=" + encode(CALLBACK)
                + "&code_challenge_method=S256&code_challenge=" + challenge(verifier) + "&state=" + state;
        }

        synchronized boolean valid(long now) {
            return !consumed && now >= started && now - started < WINDOW;
        }

        synchronized String take(String url, long now) throws Exception {
            if (!valid(now) || url == null || url.length() > 8192 || !url.startsWith(CALLBACK + "?")
                    || url.contains("#")) throw new SecurityException();
            Map<String,String> params = new HashMap<>();
            for (String pair : url.substring(CALLBACK.length()+1).split("&")) {
                String[] fields = pair.split("=",2);
                if (fields.length != 2 || params.put(URLDecoder.decode(fields[0],"UTF-8"),
                        URLDecoder.decode(fields[1],"UTF-8")) != null) throw new SecurityException();
            }
            if (!state.equals(params.get("state"))) throw new SecurityException();
            consumed = true;
            String code = params.get("code");
            if (params.containsKey("error") || code == null || code.isBlank()) throw new SecurityException();
            return "grant_type=authorization_code&client_id=" + encode(config.client)
                + "&redirect_uri=" + encode(CALLBACK) + "&code=" + encode(code) + "&code_verifier=" + verifier;
        }

        long verifyAccount(String form, Transport transport) throws Exception {
            return verifySession(form,transport,0,null).uid;
        }

        Classroom verifySession(String form, Transport transport,int org,Exchange exchange) throws Exception {
            long startedMs=System.nanoTime()/1000000;
            JSONObject token = transport.request(config.token, form, null);
            String bearer = token.getString("access_token");
            if (!"Bearer".equalsIgnoreCase(token.getString("token_type"))
                    || !bearer.matches("[A-Za-z0-9._~+/-]+=*") || token.optLong("expires_in",1) <= 0)
                throw new SecurityException();
            // An OIDC subject and a classroom user number are distinct namespaces.
            // Cross-check a numeric claim only when the provider explicitly maps one.
            long uid=0;
            if(!config.uidField.isEmpty()){
                JSONObject account=transport.request(config.account,null,bearer);
                String id=String.valueOf(account.get(config.uidField));
                if(!id.matches("[1-9][0-9]{0,18}"))throw new SecurityException();
                uid=Long.parseLong(id);
            }
            if(org==0&&uid>0)return new Classroom(uid,null);
            if(org<=0||exchange==null)throw new SecurityException();
            Classroom session=exchange.open(bearer,org);
            if(session==null||session.uid<=0||session.cookie==null||(uid>0&&!sameAccount(uid,session.uid)))
                throw new SecurityException();
            // AttendanceActivity independently checks the exchanged session's /users/me before use.
            long ttl=token.optLong("expires_in",0);
            if(ttl>0&&ttl<=86400&&session.boundDevice!=null){
                session.untilMs=startedMs+ttl*1000;
                session.granted=Arrays.asList(token.optString("scope","").split(" "));
            }
            return session;
        }
    }

    interface Exchange { Classroom open(String bearer,int org) throws Exception; }
    static final class Classroom {
        final long uid;
        final String cookie;
        final String boundDevice;
        private long untilMs;
        private List<String> granted=List.of();
        long expiry(){return untilMs;}
        private boolean deviceMatched;
        void checkDevice(String scope,java.util.function.Predicate<String> check){
            deviceMatched=hasScope(scope)&&check.test(boundDevice);
        }
        boolean allows(String scope){return deviceMatched&&hasScope(scope);}
        boolean hasScope(String scope){
            return scope!=null&&!scope.isBlank()&&granted.contains(scope)&&boundDevice!=null&&System.nanoTime()/1000000<untilMs;
        }
        Classroom(long uid,String cookie){this(uid,cookie,null);}
        private Classroom(long uid,String cookie,String device){this.uid=uid;this.cookie=cookie;boundDevice=device;}
        static Classroom from(String body,String header,List<String> cookies)throws Exception{
            String sid=header==null?"":header;
            for(String raw:cookies){
                String pair=raw.split(";",2)[0].trim();
                if(!pair.startsWith("session_id="))continue;
                String candidate=AttendanceApi.sessionHeader(pair);
                if(candidate.isEmpty()||!sid.isEmpty()&&!sid.equals(candidate))throw new SecurityException();
                sid=candidate;
            }
            String cookie="session_id="+sid;
            if(sid.isEmpty()||!sid.equals(AttendanceApi.sessionHeader(cookie)))throw new SecurityException();
            JSONObject obj=AttendanceApi.jsonObject(body);
            if(obj.has("success")&&!obj.optBoolean("success"))throw new SecurityException();
            return new Classroom(AttendanceApi.ownId(body),cookie);
        }
    }

    // TronClassAuthApi session exchange. No borrowed client IDs, persistent cookie jar or redirects.
    static Classroom exchange(String bearer,int org,String deviceField)throws Exception{
        if(org<=0)throw new SecurityException();
        HttpsURLConnection c=(HttpsURLConnection)new URL(AttendanceApi.ORIGIN+"/api/login?login=access_token").openConnection();
        try{
            c.setInstanceFollowRedirects(false);c.setUseCaches(false);
            c.setConnectTimeout(6000);c.setReadTimeout(8000);
            c.setRequestMethod("POST");c.setDoOutput(true);
            c.setRequestProperty("Content-Type","application/json; charset=utf-8");
            c.setRequestProperty("Accept","application/json");
            byte[] body=new JSONObject().put("access_token",bearer).put("org_id",org)
                .toString().getBytes(StandardCharsets.UTF_8);
            c.setFixedLengthStreamingMode(body.length);
            try(OutputStream out=c.getOutputStream()){out.write(body);}
            List<String> cookies=new ArrayList<>();
            for(var entry:c.getHeaderFields().entrySet())
                if("Set-Cookie".equalsIgnoreCase(entry.getKey()))cookies.addAll(entry.getValue());
            JSONObject reply=response(c);
            Classroom login=Classroom.from(reply.toString(),c.getHeaderField("x-session-id"),cookies);
            if(!deviceField.matches("[A-Za-z][A-Za-z0-9_]{1,63}")||!deviceField.toLowerCase(Locale.ROOT).contains("device")
                    ||!(reply.opt(deviceField) instanceof String id)||!id.matches("[a-zA-Z0-9._:-]{6,256}"))return login;
            return new Classroom(login.uid,login.cookie,id);
        }finally{c.disconnect();}
    }

    static JSONObject https(String endpoint, String form, String bearer) throws Exception {
        HttpsURLConnection c = (HttpsURLConnection)new URL(endpoint).openConnection();
        try {
            c.setInstanceFollowRedirects(false);
            c.setUseCaches(false);
            c.setConnectTimeout(6000);
            c.setReadTimeout(8000);
            c.setRequestProperty("Accept","application/json");
            if (form != null) {
                byte[] body = form.getBytes(StandardCharsets.UTF_8);
                c.setRequestMethod("POST");
                c.setDoOutput(true);
                c.setFixedLengthStreamingMode(body.length);
                c.setRequestProperty("Content-Type","application/x-www-form-urlencoded");
                try (OutputStream out = c.getOutputStream()) { out.write(body); }
            } else {
                c.setRequestProperty("Authorization","Bearer " + bearer);
            }
            return response(c);
        } finally { c.disconnect(); }
    }
    private static JSONObject response(HttpsURLConnection c)throws Exception {
            if (c.getResponseCode() != 200 || c.getContentType() == null
                    || !"application/json".equalsIgnoreCase(c.getContentType().split(";")[0].trim()))
                throw new IOException();
            try (InputStream in = c.getInputStream(); ByteArrayOutputStream bytes = new ByteArrayOutputStream()) {
                byte[] buf = new byte[4096];
                for (int n; (n = in.read(buf)) != -1;) {
                    if (bytes.size()+n > 65536) throw new IOException();
                    bytes.write(buf,0,n);
                }
                return AttendanceApi.jsonObject(bytes.toString("UTF-8"));
            }
    }
}
