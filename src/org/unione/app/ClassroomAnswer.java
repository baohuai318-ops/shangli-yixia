package org.unione.app;

import android.location.Location;
import android.os.SystemClock;
import java.io.*;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.util.function.BooleanSupplier;
import javax.net.ssl.HttpsURLConnection;
import org.json.JSONObject;
import static org.unione.app.AttendanceNativePolicy.*;

// Request shape from usst-jwgl-client TronClassRollcallApi. No custom device,
// synthetic location, teacher data or background retries.
final class ClassroomAnswer {
    static AttendanceSubmissionResult.Transport send(AttendanceOAuth.Classroom login,AttendanceApi.Event expected,AttendanceApi.Reader reader,
                     String scope,String input,Location fix,BooleanSupplier current)throws Exception {
        if(login==null||!login.allows(scope)||!current.getAsBoolean())throw new SecurityException();
        long observed=System.nanoTime()/1000000;
        AttendanceApi.Snapshot fresh=AttendanceApi.refresh(reader);
        AttendanceApi.Event event=null;
        for(var e:fresh.events())if(e.id()==expected.id()&&e.courseId()==expected.courseId()&&e.type()==expected.type())event=e;
        if(event==null||fresh.userId()!=login.uid||event.state()!=AttendanceApi.State.NOT_CONFIRMED)
            throw new SecurityException();
        var gate=readiness(event,login.uid,observed,System.nanoTime()/1000000,current.getAsBoolean(),
                new AuthorizationEvidence(login.allows(scope),fresh.userId()==login.uid,login.boundDevice!=null,
                        login.uid,event.id(),event.type(),login.expiry()));
        if(!gate.bind(login))throw new SecurityException();
        return answer(event,gate,login.boundDevice,login.cookie,input,fix,()->current.getAsBoolean()&&login.allows(scope));
    }

    private static AttendanceSubmissionResult.Transport answer(AttendanceApi.Event event,Readiness gate,String device,String cookie,
            String input,Location fix,BooleanSupplier current)throws Exception {
        JSONObject data=new JSONObject();
        if(event.type()!=AttendanceApi.Type.SELF){if(device==null||device.isBlank())throw new SecurityException();data.put("deviceId",device);}
        String action;
        switch(event.type()){
            case NUMBER -> {
                if(digit(gate,Source.USER_TYPED,input)!=Input.ACCEPTABLE_LOCAL_INPUT)throw new SecurityException();
                action="answer_number_rollcall";data.put("numberCode",input);
            }
            case SELF -> {
                if(self(gate,Source.USER_CONFIRMED,true)!=Input.ACCEPTABLE_LOCAL_INPUT)throw new SecurityException();
                action="answer_self_registration_rollcall";
            }
            case QR -> {
                action="answer_qr_rollcall";data.put("data",scannedData(gate,input));
            }
            case RADAR -> {
                if(fix==null||!fix.hasAccuracy()||gps(gate,Source.FRESH_DEVICE_GPS,fix.isFromMockProvider(),
                        fix.getProvider(),fix.getLatitude(),fix.getLongitude(),fix.getAccuracy(),
                        fix.getElapsedRealtimeNanos()/1000000,SystemClock.elapsedRealtime())!=Input.ACCEPTABLE_LOCAL_INPUT)
                    throw new SecurityException();
                action="answer?api_version=1.76";
                data.put("latitude",fix.getLatitude()).put("longitude",fix.getLongitude()).put("accuracy",fix.getAccuracy());
                if(fix.hasAltitude())data.put("altitude",fix.getAltitude());
            }
            default -> throw new SecurityException();
        }
        return transmit(event.id(),action,data,cookie,current);
    }

    /** Self-registration uses the authenticated personal browser session and no device data.
     * The school decides whether the session is allowed to answer; no retries or generated codes.
     * Request shape independently adapted from LiTang GPL-3.0 rollcall_api.dart (9077b61).
     */
    static AttendanceSubmissionResult.Transport sendCasSelf(String cookie,long user,AttendanceApi.Event expected,
            AttendanceApi.Reader reader,AttendanceApi.WebIdentity profile,BooleanSupplier current)throws Exception {
        if(cookie==null||cookie.isBlank()||user<=0||expected==null||expected.type()!=AttendanceApi.Type.SELF||!current.getAsBoolean())throw new SecurityException();
        long before=SystemClock.elapsedRealtime();
        var fresh=AttendanceApi.refreshWeb(reader,profile);
        AttendanceApi.Event selected=null;
        for(var event:fresh.events())if(event.id()==expected.id()&&event.courseId()==expected.courseId()&&event.type()==AttendanceApi.Type.SELF)selected=event;
        if(!CasSelfAttendancePolicy.maySubmit(selected,user,fresh.userId(),before,SystemClock.elapsedRealtime(),current.getAsBoolean()))throw new SecurityException();
        return transmit(selected.id(),"answer_self_registration_rollcall",new JSONObject(),cookie,current);
    }

    /** Direct CAS transport for a selected active event. No third-party client ID, no device rotation. */
    static AttendanceSubmissionResult.Transport sendCas(String cookie,long user,AttendanceApi.Event expected,
            AttendanceApi.Reader reader,AttendanceApi.WebIdentity profile,String installation,
            String input,Location fix,BooleanSupplier current)throws Exception {
        if(expected==null||cookie==null||cookie.isBlank()||user<=0||!current.getAsBoolean())throw new SecurityException();
        if(expected.type()==AttendanceApi.Type.SELF)return sendCasSelf(cookie,user,expected,reader,profile,current);
        if(!CasInstallationIdentity.valid(installation))throw new SecurityException();
        long before=SystemClock.elapsedRealtime();
        var fresh=AttendanceApi.refreshWeb(reader,profile);
        AttendanceApi.Event selected=null;
        for(var event:fresh.events())if(event.id()==expected.id()&&event.courseId()==expected.courseId()&&event.type()==expected.type())selected=event;
        var gate=casReadiness(selected,user,fresh.userId(),before,SystemClock.elapsedRealtime(),current.getAsBoolean(),true);
        if(!gate.hasWriteTransport())throw new SecurityException();
        return answer(selected,gate,installation,cookie,input,fix,current);
    }

    private static AttendanceSubmissionResult.Transport transmit(long eventId,String action,JSONObject data,String cookie,BooleanSupplier current)throws Exception {
        if(eventId<=0||cookie==null||cookie.isBlank()||!current.getAsBoolean())throw new SecurityException();
        HttpsURLConnection c=(HttpsURLConnection)new URL(AttendanceApi.ORIGIN+"/api/rollcall/"+eventId+"/"+action).openConnection();
        boolean attempted=false;
        try{
            c.setInstanceFollowRedirects(false);c.setUseCaches(false);
            c.setConnectTimeout(5000);c.setReadTimeout(6000);
            c.setRequestMethod("PUT");c.setDoOutput(true);
            c.setRequestProperty("Content-Type","application/json; charset=utf-8");
            c.setRequestProperty("Cookie",cookie);
            String officialSession=AttendanceApi.sessionHeader(cookie);if(!officialSession.isEmpty())c.setRequestProperty("x-session-id",officialSession);
            byte[] body=data.toString().getBytes(StandardCharsets.UTF_8);
            c.setFixedLengthStreamingMode(body.length);
            if(!current.getAsBoolean())throw new SecurityException();
            attempted=true;
            try(OutputStream out=c.getOutputStream()){
                if(!current.getAsBoolean())throw new SecurityException();
                out.write(body);
            }
            int status=c.getResponseCode();
            if(status==401||status==403||status==429)return AttendanceSubmissionResult.response(status);
            InputStream stream=status>=400?c.getErrorStream():c.getInputStream();
            String response="";
            if(stream!=null)try(InputStream in=stream){
                ByteArrayOutputStream buffer=new ByteArrayOutputStream();
                byte[] chunk=new byte[4096];int n;
                while((n=in.read(chunk))!=-1){
                    if(buffer.size()+n>65536)return AttendanceSubmissionResult.Transport.UNCERTAIN;
                    buffer.write(chunk,0,n);
                }
                response=new String(buffer.toByteArray(),StandardCharsets.UTF_8);
            }
            return AttendanceSubmissionResult.response(status,response); // Only an independent record confirms attendance.
        }catch(Exception e){return attempted?AttendanceSubmissionResult.Transport.UNCERTAIN:AttendanceSubmissionResult.Transport.NOT_SENT;}finally{c.disconnect();}
    }
}
