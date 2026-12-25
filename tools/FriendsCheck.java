package nova.visuals;

import java.net.Socket;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Map;
import static nova.visuals.FriendsApi.*;

/** The parts of Friends that work without the game. */
public class FriendsCheck {
    public static void main(String[] args) throws Exception {
        var search=new MenuSearch();
        search.insert("\u0434\u0440\u0443\u0437\u0456",0);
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
        System.out.println("PASS navigation, search, Google loopback");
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