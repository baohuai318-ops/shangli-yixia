package org.unione.app;
import java.security.*;
import java.util.Base64;
public class PolicyTest {
    public static void main(String[] args)throws Exception{
        KeyPairGenerator g=KeyPairGenerator.getInstance("RSA");g.initialize(2048);KeyPair pair=g.generateKeyPair();
        Signature signer=Signature.getInstance("SHA256withRSA");
        signer.initSign(pair.getPrivate());byte[] bytes="{}".getBytes();signer.update(bytes);
        String sig=Base64.getEncoder().encodeToString(signer.sign()),key=Base64.getEncoder().encodeToString(pair.getPublic().getEncoded());
        Policy.verify(bytes,key,sig);
        try{Policy.verify("changed".getBytes(),key,sig);throw new AssertionError();}catch(SignatureException expected){}
        String js="querySelector('.title')";
        if(!Policy.selector(js,".title",".course .heading").contains(".heading")||!Policy.selector(js,".title","x');").equals(js))throw new AssertionError();
        System.out.println("Policy passed");
    }
}