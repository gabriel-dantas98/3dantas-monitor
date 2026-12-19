package br.com.gdantas.watch;

import static org.junit.Assert.*;
import static org.robolectric.Shadows.shadowOf;
import android.os.*;
import java.util.*;
import java.util.concurrent.TimeUnit;
import java.util.function.Consumer;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;

/** No radios. Deliver only frames that the two real PhoneLink endpoints send. */
@RunWith(RobolectricTestRunner.class)
@Config(sdk=35)
public class LinkTest {
    static final class Wire implements PhoneLink.Transport {
        String id;
        Wire peer;
        boolean closed;
        PhoneLink.Receiver receiver;
        String lastPath;
        byte[] lastPayload;
        List<String> nodes;
        Handler handler = new Handler(Looper.getMainLooper());
        Wire(String id){this.id=id;}
        public void start(PhoneLink.Receiver receiver,Runnable ok,Runnable error){
            this.receiver=receiver;
            handler.post(ok);
        }
        public void nearby(Consumer<List<String>> found,Runnable error){
            handler.post(()->found.accept(nodes==null?Collections.singletonList(peer.id):nodes));
        }
        public void send(String node,String path,byte[] bytes,Runnable ok,Runnable error){
            assertEquals(peer.id,node);
            byte[] data=bytes.clone();
            lastPath=path;lastPayload=data.clone();
            handler.post(()->{
                ok.run();
                if(!peer.closed && peer.receiver!=null)peer.receiver.receive(id,path,data);
            });
        }
        public void close(){closed=true;}
    }
    static final class Listener implements PhoneLink.Listener {
        PhoneLink.State state;
        int count;
        @Override public void onState(PhoneLink.State next){state=next;}
        @Override public void onToken(String token,String language){
            assertEquals("token-fixture-1234",token);
            assertEquals("pt",language);
            count++;
        }
    }
    Wire w=new Wire("watch"), p=new Wire("phone");
    Listener watch=new Listener(), phone=new Listener();
    PhoneLink left,right;
    static void idle(){shadowOf(Looper.getMainLooper()).idleFor(2,TimeUnit.SECONDS);}
    void connect(){
        w.peer=p;p.peer=w;
        right=PhoneLink.phone(p,phone);
        left=PhoneLink.watch(w,watch);
        idle();
    }
    @Test public void ackRequiresSavedSession(){
        connect();
        assertEquals(PhoneLink.State.READY,phone.state);
        assertEquals(0,watch.count);
        right.send("token-fixture-1234","pt");
        idle();
        assertEquals(1,watch.count);
        assertNotEquals(PhoneLink.State.DONE,phone.state);
        left.saved(true);idle();
        assertEquals(PhoneLink.State.DONE,phone.state);
        assertEquals(PhoneLink.State.DONE,watch.state);
        w.receiver.receive("phone",p.lastPath,p.lastPayload.clone());
        idle();
        assertEquals(1,watch.count);
        left.close();right.close();
    }
    @Test public void moreThanOnePeerBlocksDelivery(){
        w.nodes=Arrays.asList("first","second");
        connect();
        assertNotEquals(PhoneLink.State.READY,phone.state);
        assertEquals(0,watch.count);
        left.close();right.close();
    }
    @Test public void closedWindowDoesNotAcceptTransfer(){
        connect();
        shadowOf(Looper.getMainLooper()).idleFor(130,TimeUnit.SECONDS);
        assertNotEquals(PhoneLink.State.READY,phone.state);
        assertNotEquals(PhoneLink.State.READY,watch.state);
        assertEquals(0,watch.count);
        left.close();right.close();
    }
    @Test public void cannotAcknowledgeFailedStorage(){
        connect();
        right.send("token-fixture-1234","pt");idle();
        assertEquals(1,watch.count);
        left.saved(false);idle();
        assertNotEquals(PhoneLink.State.DONE,phone.state);
        assertNotEquals(PhoneLink.State.DONE,watch.state);
        left.close();right.close();
    }
}
