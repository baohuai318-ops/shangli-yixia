package org.unione.app;
import java.security.*;
import java.security.spec.X509EncodedKeySpec;
import java.util.Base64;
final class Policy {
    static void verify(byte[] body,String encoded,String signature)throws GeneralSecurityException{
        PublicKey key=KeyFactory.getInstance("RSA").generatePublic(new X509EncodedKeySpec(Base64.getDecoder().decode(encoded)));
        Signature s=Signature.getInstance("SHA256withRSA");
        s.initVerify(key);s.update(body);
        if(!s.verify(Base64.getDecoder().decode(signature.trim())))throw new SignatureException();
    }
    static String selector(String base,String old,String replacement){
        if(!replacement.matches("[.#]?[a-zA-Z][a-zA-Z0-9_-]{0,63}( [.#]?[a-zA-Z][a-zA-Z0-9_-]{0,63}){0,3}"))return base;
        return base.replace("('"+old+"')","('"+replacement+"')");
    }
}