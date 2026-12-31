import javax.crypto.*;import javax.crypto.spec.*;import java.util.*;import java.nio.file.*;
public class Dec{public static void main(String[] a)throws Exception{byte[] k=Base64.getDecoder().decode(System.getenv("CRYPTO_AES_KEY").trim());
String s=Files.readString(Path.of(a[0])).trim();byte[] in=Base64.getDecoder().decode(s.substring(3));Cipher c=Cipher.getInstance("AES/GCM/NoPadding");
c.init(Cipher.DECRYPT_MODE,new SecretKeySpec(k,"AES"),new GCMParameterSpec(128,in,0,12));System.out.println("복호화 OK, 글자수 "+new String(c.doFinal(in,12,in.length-12),"UTF-8").length());}}
