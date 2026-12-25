package org.unione.app;
import java.net.URI;
import java.util.Locale;
final class UpdatePolicy {
    static boolean valid(String url,String sha,long actual,long next){
        if(actual<1||next<=actual||sha==null||!sha.matches("(?i)[0-9a-f]{64}"))return false;
        try{URI uri=URI.create(url);return "https".equalsIgnoreCase(uri.getScheme())&&uri.getHost()!=null&&uri.getUserInfo()==null&&uri.getFragment()==null;}
        catch(Exception e){return false;}
    }
    static boolean redirectAllowed(String from,String to){
        try{
            URI a=URI.create(from),b=URI.create(to);
            if(!"https".equalsIgnoreCase(b.getScheme())||b.getHost()==null||b.getUserInfo()!=null||b.getFragment()!=null||(b.getPort()!=-1&&b.getPort()!=443))return false;
            if(a.getHost()!=null&&a.getHost().equalsIgnoreCase(b.getHost()))return true;
            return "github.com".equalsIgnoreCase(a.getHost())&&("release-assets.githubusercontent.com".equalsIgnoreCase(b.getHost())||"objects.githubusercontent.com".equalsIgnoreCase(b.getHost()));
        }catch(Exception bad){return false;}
    }
    static String hex(byte[] b){StringBuilder s=new StringBuilder();for(byte v:b)s.append(String.format(Locale.ROOT,"%02x",v&255));return s.toString();}
}