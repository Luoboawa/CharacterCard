package cc;

import java.util.Set;
import net.luckperms.api.LuckPermsProvider;
import net.luckperms.api.event.node.NodeMutateEvent;
import net.luckperms.api.model.user.User;
import net.luckperms.api.node.Node;
import net.luckperms.api.node.types.PermissionNode;
import net.luckperms.api.util.Tristate;

/** Offline support for direct per-user, context-free grants and denials. */
final class LuckPermsHook {
    private static final String USE="charactercard.use";
    static Boolean direct(Set<Node> nodes) {
        for(var node:nodes)
            if(node instanceof PermissionNode && USE.equalsIgnoreCase(node.getKey()) &&
                node.getContexts().isEmpty() && !node.hasExpired()) return node.getValue();
        return null;
    }
    static Runnable attach(CharacterCard plugin) {
        var api=LuckPermsProvider.get();
        var subscription=api.getEventBus().subscribe(plugin,NodeMutateEvent.class,event->{
            if(!(event.getTarget() instanceof User user)) return;
            Boolean before=direct(event.getDataBefore()), after=direct(event.getDataAfter());
            if(java.util.Objects.equals(before,after)) return;
            plugin.offlinePermission(user.getUniqueId(),()->after!=null ? after :
                user.getCachedData().getPermissionData(api.getContextManager().getStaticQueryOptions())
                    .checkPermission(USE)!=Tristate.FALSE);
        });
        return subscription::close;
    }
}
