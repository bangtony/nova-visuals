package nova.visuals;

import java.awt.image.BufferedImage;
import java.io.File;
import java.net.Socket;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Map;
import javax.imageio.ImageIO;
import static nova.visuals.Friends.*;
import static nova.visuals.FriendsApi.*;

public class FriendsCheck {
    public static void main(String[] args) throws Exception {
        var search=new MenuSearch();
        search.insert("друзі",0);
        assert search.results.getFirst().page()==Menu.FRIENDS;
        assert Menu.linkAt(166,1042)==Menu.FRIENDS;
        try (Callback local=new Callback()) {
            int port=local.bind();
            for (String state:List.of("wrong","expected")) {
                try (var socket=new Socket("127.0.0.1",port)) {
                    socket.getOutputStream().write(("GET /nova/google-callback?state="+state+"&code=test HTTP/1.1\r\n\r\n").getBytes(StandardCharsets.UTF_8));
                }
            }
            assert local.code("expected").equals("test");
        }
        var friend=new Contact("Mira","friends","Online","В Minecraft",0);
        var people=List.of(friend,new Contact("Altair","friends","Busy","Building a new world",3),
                new Contact("Lunar","friends","Away","",0), new Contact("Kai","friends","Offline","",0),
                new Contact("Cosmos","requests","Offline","",0));
        var messages=List.of(new Message(1,"Привіт! Як справи?",false,1798030011L,true),
                new Message(2,"Вже на сервері. Зустрічаємось біля порталу?",true,1798030017L,true),
                new Message(3,"Sure! Give me a minute.",false,1798030021L,false));
        for (boolean light:new boolean[]{true,false}) for (Page p:Page.values()) {
            var style=new Appearance(94,0xffc385ff,light);
            var v=new View(p,p.ordinal()<=Page.REGISTER.ordinal()?"":"Nova","Online","Exploring the End",people,
                    p==Page.PROFILE?"requests":"friends",0,p==Page.PROFILE?people.getLast():p==Page.CHAT?friend:null,
                    messages,0,false,false,"ABC123456","","",false,style);
            var image=new BufferedImage(W/2,H/2,BufferedImage.TYPE_INT_ARGB);
            var layout=FriendsArt.paint(image,v);
            if (p==Page.LOGIN) {
                assert "google".equals(layout.hit(180,824));
                assert "microsoft".equals(layout.hit(651,832));
            }
            for (var hit:layout.hits()) {
                assert hit.x()>=0 && hit.y()>=0 && hit.x()+hit.w()<=W && hit.y()+hit.h()<=H : hit;
                assert hit.action().equals(layout.hit(hit.x()+hit.w()/2.,hit.y()+hit.h()/2.)) : hit;
            }
            if (FriendsArt.field(p)!=null) {
                var field=FriendsArt.field(p);
                var input=new BufferedImage(FriendsArt.FIELD_W/2,FriendsArt.FIELD_H/2,BufferedImage.TYPE_INT_ARGB);
                FriendsArt.input(input,new Editor(p,p==Page.STATUS?"Exploring the End":"",0,false,style));
                var g=image.createGraphics();
                g.drawImage(input,field.x()/2,field.y()/2,null);
                g.dispose();
            }
            ImageIO.write(image,"png",new File("build/smoke/friends-"+p+"-"+light+".png"));
        }
        // Last visible contact, unread priority, and pagination must stay clear of the footer.
        var many=new java.util.ArrayList<Contact>();
        for (int n=0;n<=ROWS;n++) many.add(new Contact("Very_Long_Nickname_"+n,"friends","Online","Hello",n==ROWS?123:0));
        var style=new Appearance(94,0xffc385ff,false);
        var image=new BufferedImage(W/2,H/2,BufferedImage.TYPE_INT_ARGB);
        for (Page p:List.of(Page.WELCOME,Page.CHAT)) {
            var v=new View(p,"Nova","Online","",many,"friends",1,p==Page.CHAT?many.getLast():null,
                    java.util.Collections.nCopies(15,messages.getFirst()),0,true,true,"","","",false,style);
            var layout=FriendsArt.paint(image,v);
            var last="peer:"+many.getLast().name();
            assert last.equals(layout.hit(80,1020));
            assert "add".equals(layout.hit(80,1110));
            if (p==Page.WELCOME) {
                assert last.equals(layout.hit(624,906));
                assert "tab:requests".equals(layout.hit(880,623));
            } else {
                assert layout.limit()>0;
                assert "older".equals(layout.hit(600,250));
                assert "newer".equals(layout.hit(780,250));
                assert "input".equals(layout.hit(1130,1110));
                assert "submit".equals(layout.hit(1370,1110));
            }
        }
        System.out.println("PASS navigation, search, Google loopback, 18 page renders, crowded contacts and chat");
        if (args.length>0) {
            var start=post(null,Map.of("op","google","port",57788));
            assert start.url().startsWith("https://accounts.google.com/") && start.url().contains("code_challenge=");
            var ms=post(null,Map.of("op","microsoft"));
            assert ms.userCode()!=null && ms.delay()>=5;
            assert post(null,Map.of("op","finish","ticket",ms.ticket())).delay()>0;
            try { post(null,Map.of("op","sync")); throw new AssertionError(); }
            catch (Failure e) { assert e.expired; }
            System.out.println("PASS public API, auth initiation, pending state and unauthorized access");
        }
    }
}
