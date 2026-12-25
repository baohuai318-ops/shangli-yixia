package org.unione.app;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.*;

/** Account-bound Chaoxing cookie snapshot. Reference ChaoXingClient reads
 * UID/_uid as the provider's stable account identity. This class never exposes
 * or logs cookies/IDs. Scope rotation and exact course identity must also be
 * checked by callers. Volatile session-cookie rotations are not account swaps.
 */
final class CxSessionGuard {
    private CxSessionGuard(){}
    static final class Snapshot {
        private final String fingerprint,uid,fid;
        private Snapshot(String fingerprint,String uid,String fid){this.fingerprint=fingerprint;this.uid=uid;this.fid=fid;}
    }
    static Snapshot capture(String raw){
        if(raw==null||raw.isBlank()||raw.length()>16384||raw.contains("\r")||raw.contains("\n"))return null;
        List<String> entries=new ArrayList<>();Set<String> uids=new HashSet<>(),schools=new HashSet<>();
        for(String field:raw.split(";")){
            String part=field.trim();if(part.isEmpty())continue;
            int eq=part.indexOf('=');if(eq<=0)return null;
            String key=part.substring(0,eq).trim(),value=part.substring(eq+1).trim();
            if(key.isEmpty())return null;
            entries.add(key+"="+value);
            if("UID".equals(key)||"_uid".equals(key)){
                if(value.startsWith("\"")&&value.endsWith("\"")&&value.length()>2)value=value.substring(1,value.length()-1);
                if(!value.matches("[0-9]{1,32}")||value.matches("0+"))return null;
                uids.add(value);
            }
            if("fid".equalsIgnoreCase(key)){
                if(value.isBlank())return null;
                schools.add(value);
            }
        }
        if(entries.isEmpty()||uids.size()>1||schools.size()>1)return null;
        Collections.sort(entries);
        return new Snapshot(hash(String.join("\u0000",entries)),uids.isEmpty()?null:hash(uids.iterator().next()),schools.isEmpty()?null:hash(schools.iterator().next()));
    }
    static boolean sameAccount(String before,String after){return sameAccount(capture(before),after);}
    static boolean sameAccount(Snapshot before,String after){
        Snapshot now=capture(after);if(before==null||now==null)return false;
        if(Objects.equals(before.fingerprint,now.fingerprint))return true;
        // Reference's stable UID cookie is required on both snapshots before
        // ignoring any rotating authentication/session metadata. School identity
        // also cannot change or disappear.
        return before.uid!=null&&before.uid.equals(now.uid)&&Objects.equals(before.fid,now.fid);
    }
    static boolean destinationAllowed(Snapshot before,String exactDestinationCookie){
        Snapshot dest=capture(exactDestinationCookie);if(before==null||dest==null)return false;
        // Exact destination cookies may have different path/domain attributes and
        // lack UID. Never accept an explicitly different account or school.
        return (before.uid==null||dest.uid==null||before.uid.equals(dest.uid))
                &&(before.fid==null||dest.fid==null||before.fid.equals(dest.fid));
    }
    /** Compare provider identity from an official response to our verified
     * signed-in account. Never return the account identifier itself. */
    static boolean matchesUid(Snapshot snapshot,String candidate){
        return snapshot!=null&&snapshot.uid!=null&&candidate!=null&&candidate.matches("[0-9]{1,32}")
                &&snapshot.uid.equals(hash(candidate));
    }
    private static String hash(String value){
        try{byte[] digest=MessageDigest.getInstance("SHA-256").digest(value.getBytes(StandardCharsets.UTF_8));
            StringBuilder out=new StringBuilder(64);for(byte b:digest){int v=b&255;out.append(Character.forDigit(v>>>4,16)).append(Character.forDigit(v&15,16));}return out.toString();
        }catch(Exception impossible){throw new IllegalStateException("SHA-256 unavailable");}
    }
}
