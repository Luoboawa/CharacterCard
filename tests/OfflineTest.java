import static org.mockito.Mockito.*;
import java.util.*;
import java.util.function.Consumer;
import net.luckperms.api.*;
import net.luckperms.api.event.*;
import net.luckperms.api.event.node.NodeMutateEvent;
import net.luckperms.api.model.user.User;
import net.luckperms.api.node.types.PermissionNode;
import net.luckperms.api.context.ImmutableContextSet;
import org.bukkit.event.player.PlayerQuitEvent;
import java.sql.*;

public class OfflineTest {
    static Consumer<NodeMutateEvent> callback;
    static void test() throws Exception {
        var p=DialogTest.player;
        DialogTest.plugin.getClass().getMethod("quit",PlayerQuitEvent.class)
           .invoke(DialogTest.plugin,new PlayerQuitEvent(p,(net.kyori.adventure.text.Component)null, PlayerQuitEvent.QuitReason.DISCONNECTED));
        var user=mock(User.class);
        var id=p.getUniqueId(); when(user.getUniqueId()).thenReturn(id);
        try(var db=DriverManager.getConnection("jdbc:sqlite:"+DialogTest.folder.toPath().resolve("cards.db"));
            var q=db.createStatement()){
            for(boolean allow:new boolean[]{false,true}){
                var event=mock(NodeMutateEvent.class);
                when(event.getTarget()).thenReturn(user);
                var node=mock(PermissionNode.class);
                when(node.getKey()).thenReturn("charactercard.use");
                when(node.getValue()).thenReturn(allow);
                var context=mock(ImmutableContextSet.class);
                when(context.isEmpty()).thenReturn(true);
                when(node.getContexts()).thenReturn(context);
                when(event.getDataAfter()).thenReturn(Set.of(node));
                callback.accept(event);
                Thread.sleep(250);
                try(var rs=q.executeQuery("select visible from cards")){
                    if(!rs.next()||rs.getBoolean(1)!=allow) throw new AssertionError("wrong visibility");
                }
            }
        }
        DialogTest.logger.info("PASS offline permissions via simulated LuckPerms events");
    }
    public static void main(String[] args) throws Exception {
        var api=mock(LuckPerms.class);
        var bus=mock(EventBus.class);
        when(api.getEventBus()).thenReturn(bus);
        var register=LuckPermsProvider.class.getDeclaredMethod("register",LuckPerms.class);
        register.setAccessible(true);
        register.invoke(null,api);
        doAnswer(i->{callback=i.getArgument(2);return mock(EventSubscription.class);})
            .when(bus).subscribe(any(),eq(NodeMutateEvent.class),any());
        DialogTest.setup=()->when(DialogTest.server.getPluginManager().isPluginEnabled("LuckPerms")).thenReturn(true);
        DialogTest.after=()->{try {test();}catch(Exception e){throw new RuntimeException(e);}};
        DialogTest.main(args);
    }
}
