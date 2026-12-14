package egg.client.chess;

import egg.client.module.misc.GlobalsNetClient;
import java.nio.charset.StandardCharsets;
import java.security.*;
import java.util.*;
import java.util.concurrent.ArrayBlockingQueue;
import javax.crypto.Cipher;
import javax.crypto.spec.GCMParameterSpec;
import javax.crypto.spec.SecretKeySpec;

final class Room implements GlobalsNetClient.Channel {
    private static final SecureRandom RANDOM = new SecureRandom();
    private static final Base64.Encoder ENCODE = Base64.getUrlEncoder().withoutPadding();
    private static String token(int size) {
        byte[] bytes=new byte[size];
        RANDOM.nextBytes(bytes);
        return ENCODE.encodeToString(bytes);
    }
    static String createCode(){return token(16);}
    final String code;
    final boolean host;
    private final String id=token(9), topic;
    private final SecretKeySpec key;
    private final ArrayBlockingQueue<String> pending=new ArrayBlockingQueue<>(32);
    private final GlobalsNetClient client=new GlobalsNetClient(this);
    private volatile String state;
    private volatile boolean connected;
    private String peer="", sent="";
    private long lastSeen, lastSend, serial, received;
    private boolean paired;
    boolean resigned;
    Room(String code, boolean host) {
        this.code=code;
        this.host=host;
        if(!code.matches("[A-Za-z0-9_-]{22}"))throw new IllegalArgumentException();
        byte[] secret=Base64.getUrlDecoder().decode(code);
        if(!ENCODE.encodeToString(secret).equals(code))throw new IllegalArgumentException();
        key=new SecretKeySpec(secret,"AES");
        try {topic="egg/chess/v1/"+ENCODE.encodeToString(MessageDigest.getInstance("SHA-256").digest(secret));}
        catch(GeneralSecurityException e){throw new IllegalStateException(e);}
    }
    void start(Board board){update(board);client.start();}
    void close(){client.stop();}
    public String topic(){return topic;}
    public void connected(boolean value){connected=value;}
    boolean ready(){return connected && paired && System.nanoTime()-lastSeen<8_000_000_000L;}
    String status(){
        if(!connected)return "Подключение…";
        if(!paired)return host?"Ждём второго игрока":"Ищем комнату…";
        return ready()?(host?"Вы играете белыми":"Вы играете чёрными"):"Ждём соперника…";
    }
    private void update(Board b) {
        state=(host?"w":"b")+" "+id+" "+(peer.isEmpty()?"-":peer)+" "+b.ply+" "+
                (b.ply==0?"-":b.moves.getLast())+" "+(resigned?"1":"0");
    }
    // Both clients repeat their latest ply until the peer catches up. At most one ply can be missing.
    void tick(Board b){
        for(String packet;(packet=pending.poll())!=null;){
            String[] fields=packet.split(" ");
            if(fields.length!=7 || !fields[0].equals(host?"b":"w") || !fields[1].matches("[A-Za-z0-9_-]{12}"))continue;
            if(!peer.isEmpty() && !fields[1].equals(peer))continue;
            boolean addressed=fields[2].equals(id);
            if(!addressed && (!fields[2].equals("-") || paired))continue;
            if(!fields[3].matches("[0-9]{1,6}") || !fields[6].matches("[0-9]{1,16}"))continue;
            long sequence=Long.parseLong(fields[6]);
            if(sequence<=received)continue;
            int ply=Integer.parseInt(fields[3]);
            if(ply>b.ply+1 || ply<b.ply-1 || (!addressed && ply!=0))continue;
            if(ply==b.ply+1 && (host==b.white || !b.play(fields[4])))continue;
            if(ply==b.ply && ply>0 && !b.moves.getLast().equals(fields[4]))continue;
            peer=fields[1];
            paired=addressed;
            received=sequence;
            lastSeen=System.nanoTime();
            if(addressed && fields[5].equals("1") && b.result.isEmpty()) b.result="Соперник сдался";
        }
        update(b);
    }
    public String poll(long now){
        String snapshot=state;
        if(!connected || snapshot==null || (snapshot.equals(sent) && now-lastSend<1500))return null;
        try {
            byte[] nonce=new byte[12]; RANDOM.nextBytes(nonce);
            Cipher cipher=Cipher.getInstance("AES/GCM/NoPadding");
            cipher.init(Cipher.ENCRYPT_MODE,key,new GCMParameterSpec(128,nonce));
            byte[] msg=cipher.doFinal((snapshot+" "+(++serial)).getBytes(StandardCharsets.US_ASCII));
            sent=snapshot;lastSend=now;
            return ENCODE.encodeToString(nonce)+ENCODE.encodeToString(msg);
        } catch(GeneralSecurityException e){throw new IllegalStateException(e);}
    }
    public void receive(String payload){
        if(payload.length()<40 || payload.length()>240)return;
        try {
            byte[] bytes=Base64.getUrlDecoder().decode(payload);
            Cipher cipher=Cipher.getInstance("AES/GCM/NoPadding");
            cipher.init(Cipher.DECRYPT_MODE,key,new GCMParameterSpec(128,bytes,0,12));
            String msg=new String(cipher.doFinal(bytes,12,bytes.length-12),StandardCharsets.US_ASCII);
            if(msg.startsWith(host?"b ":"w "))pending.offer(msg);
        }catch(IllegalArgumentException | GeneralSecurityException ignored){}
    }
}
