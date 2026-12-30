package cc;

import cc.Store.*;

import org.bukkit.*;
import org.bukkit.attribute.*;
import org.bukkit.command.*;
import org.bukkit.entity.Player;
import org.bukkit.event.*;
import org.bukkit.event.player.*;
import org.bukkit.inventory.EquipmentSlot;
import org.bukkit.plugin.java.JavaPlugin;
import java.util.*;
import java.util.concurrent.*;

import java.util.logging.Level;
import static cc.Store.check;

public final class CharacterCard extends JavaPlugin implements Listener {
    final Store data = new Store();
    final Map<UUID,UUID> sessions = new ConcurrentHashMap<>();
    private final ExecutorService db = Executors.newSingleThreadExecutor(Thread.ofPlatform().name("CharacterCard-SQLite").factory());
    private final Map<UUID,Boolean> observed = new ConcurrentHashMap<>();
    private final Set<UUID> loading = ConcurrentHashMap.newKeySet();
    private final Screens ui = new Screens(this);
    private NamespacedKey scaleKey;
    private volatile boolean shift;
    volatile long nameDelay, heightDelay, requestDelay;
    private Placeholders expansion;
    private Runnable unsubscribe;
    private volatile boolean stopping;

    @Override public void onEnable() {
        saveDefaultConfig();
        settings();
        scaleKey=new NamespacedKey(this,"height");
        var file=getDataFolder().toPath().resolve("cards.db").toAbsolutePath().toString();
        db.execute(()-> {
            try {
                data.open(file);
                getLogger().info("角色卡数据库已就绪");
            } catch(Exception ex) { getLogger().log(Level.SEVERE,"打开 cards.db 失败，已停止读写",ex); }
        });
        getServer().getPluginManager().registerEvents(this,this);
        if (getServer().getPluginManager().isPluginEnabled("PlaceholderAPI")) {
            expansion=new Placeholders(this);
            if (!expansion.register()) { getLogger().warning("无法注册 character 变量"); expansion=null; }
        }
        if (getServer().getPluginManager().isPluginEnabled("LuckPerms")) {
            try { unsubscribe=LuckPermsHook.attach(this); }
            catch(RuntimeException | LinkageError ex) { getLogger().log(Level.WARNING,"未启用离线权限联动",ex); }
        }
        Bukkit.getOnlinePlayers().forEach(this::watch);
    }
    private void settings() {
        shift=getConfig().getBoolean("shift-right-click",true);
        nameDelay=TimeUnit.HOURS.toMillis(Math.clamp(getConfig().getLong("name-cooldown-hours",24),0,8760));
        heightDelay=TimeUnit.HOURS.toMillis(Math.clamp(getConfig().getLong("height-cooldown-hours",24),0,8760));
        requestDelay=TimeUnit.SECONDS.toMillis(Math.clamp(getConfig().getLong("request-cooldown-seconds",60),0,86400));
    }
    @Override public void onDisable() {
        stopping=true;
        sessions.clear();
        if(unsubscribe!=null) unsubscribe.run();
        if (expansion!=null) expansion.unregister();
        db.execute(()->{
            try { data.close(); } catch(Exception ex) { getLogger().log(Level.SEVERE,"数据库关闭失败",ex); }
        });
        db.shutdown();
        try {
            if(!db.awaitTermination(15,TimeUnit.SECONDS)) getLogger().warning("数据库仍在写入，请等待完成");
        } catch(InterruptedException ex) { Thread.currentThread().interrupt(); }
    }

    static boolean has(Player p,String node) { return p.hasPermission("charactercard."+node); }
    void require(Player p,String node) {
        check(data.ready() && !loading.contains(p.getUniqueId()),"资料载入中，请稍后再试");
        boolean admin=node.equals("admin");
        check((admin || has(p,"use")) && has(p,node),"你没有此操作的权限");
    }
    void run(Player p,Runnable action) {
        if(stopping) return;
        p.getScheduler().run(this,t->{
            if(!p.isOnline()) return;
            try { action.run(); }
            catch(IllegalArgumentException ex) { p.sendMessage("§c"+ex.getMessage()); }
        },null);
    }
    void tell(UUID id,String message) {
        var other=Bukkit.getPlayer(id);
        if(other!=null) run(other,()->{ if(has(other,"use")) other.sendMessage("§b[角色卡] §f"+message); });
    }
    @FunctionalInterface interface Write { void execute() throws Exception; }
    void submit(Player p, Write work, Runnable done) {
        var id=p.getUniqueId();
        var token=UUID.randomUUID();
        sessions.put(id,token);
        db.execute(()->{
            try {
                work.execute();
                run(p,()->{
                    boolean active=sessions.remove(id,token);
                    if(active) done.run();
                    else p.sendMessage("§a角色卡操作已保存");
                });
            } catch(IllegalArgumentException ex) {
                run(p,()->{sessions.remove(id,token); p.sendMessage("§c"+ex.getMessage());});
            } catch(Exception ex) {
                getLogger().log(Level.SEVERE,"保存失败",ex);
                run(p,()->{sessions.remove(id,token);p.sendMessage("§c保存失败，请联系管理员");});
            }
        });
    }
    // An explicit height edit must still apply if another menu opened during the SQL write.
    void saveHeight(Player p,Card expected,int cm,Info create) {
        var id=p.getUniqueId();
        var account=p.getName();
        long now=System.currentTimeMillis();
        submit(p,()->{
            Card saved=create==null ? data.resize(expected,cm,now,heightDelay)
                : data.save(id,account,null,create,cm,false,now,nameDelay);
            run(p,()->{
                Card latest=data.get(id);
                if(latest!=null && latest.sized()==saved.sized() && latest.visible() && has(p,"use") && has(p,"height"))
                    apply(p,cm);
            });
        },()->ui.show(p,id,false));
    }
    private void apply(Player p,int cm) {
        var scale=p.getAttribute(Attribute.SCALE);
        if(scale==null) return;
        scale.removeModifier(scaleKey);
        if(cm!=180) scale.addModifier(new AttributeModifier(scaleKey,cm/180.0-1,AttributeModifier.Operation.MULTIPLY_SCALAR_1));
    }
    private void clearScale(Player p) {
        var scale=p.getAttribute(Attribute.SCALE);
        if(scale!=null && scale.getModifier(scaleKey)!=null) scale.removeModifier(scaleKey);
    }
    // Never restore a saved size on login, respawn, permission restoration or normal edits.
    private void watch(Player p) {
        UUID id=p.getUniqueId();
        loading.add(id);
        p.getScheduler().runAtFixedRate(this,t->{
            if(!data.ready() || !p.isOnline()) return;
            boolean allowed=has(p,"use");
            if(!allowed || data.get(id)==null || !has(p,"height")) clearScale(p);
            if(Objects.equals(observed.put(id,allowed),allowed)) return;
            var account=p.getName();
            if(!allowed) sessions.remove(id);
            db.execute(()->{
                try { data.presence(id,account,allowed); loading.remove(id); }
                catch(Exception ex) { observed.remove(id); getLogger().log(Level.SEVERE,"权限状态写入失败",ex); }
            });
        },null,1,40);
    }
    void offlinePermission(UUID id,java.util.function.BooleanSupplier value) {
        if(stopping || observed.containsKey(id) || loading.contains(id)) return;
        db.execute(()->{
            var c=data.get(id);
            if(c==null || observed.containsKey(id) || loading.contains(id)) return;
            try { data.presence(id,c.account(),value.getAsBoolean()); }
            catch(Exception ex) {getLogger().log(Level.WARNING,"更新离线权限失败",ex);}
        });
    }
    @EventHandler public void join(PlayerJoinEvent e) { watch(e.getPlayer()); }
    @EventHandler public void quit(PlayerQuitEvent e) {
        var p=e.getPlayer();
        var id=p.getUniqueId();
        sessions.remove(id);
        observed.remove(id);
        loading.remove(id);
        if(data.ready() && !has(p,"use")) {
            clearScale(p);
            String account=p.getName();
            db.execute(()->{try { data.presence(id,account,false); }
                catch(Exception ex){getLogger().log(Level.SEVERE,"离线权限写入失败",ex);} });
        }
    }
    @EventHandler(ignoreCancelled=true,priority=EventPriority.HIGH)
    public void interact(PlayerInteractEntityEvent e) {
        var p=e.getPlayer();
        if(!shift || e.getHand()!=EquipmentSlot.HAND || !p.isSneaking() || !(e.getRightClicked() instanceof Player target)
            || !has(p,"use") || !has(p,"view")) return;
        var id=target.getUniqueId();
        if(!data.visible(id)) return;
        e.setCancelled(true);
        run(p,()->ui.show(p,id,false));
    }

    UUID resolve(String account) {
        Player target=Bukkit.getPlayerExact(account);
        Card c=target!=null ? data.get(target.getUniqueId()) : data.find(account);
        check(c!=null,"未找到该游戏账号的角色卡");
        return c.id();
    }
    @Override public boolean onCommand(CommandSender sender,Command cmd,String label,String[] args) {
        String sub=args.length==0?"":args[0].toLowerCase(Locale.ROOT);
        if(sub.equals("reload")) {
            if(!sender.hasPermission("charactercard.reload")) { sender.sendMessage("§c权限不足"); return true; }
            Bukkit.getGlobalRegionScheduler().run(this,t->{
                reloadConfig(); settings();
                if(sender instanceof Player p) run(p,()->p.sendMessage("§a角色卡配置已重载"));
                else sender.sendMessage("角色卡配置已重载");
            });
            return true;
        }
        if(!(sender instanceof Player p)) { sender.sendMessage("请在游戏内使用角色卡界面"); return true; }
        run(p,()->{
            UUID id=p.getUniqueId();
            switch(sub) {
                case "" -> ui.show(p,id,false);
                case "create","edit" -> ui.edit(p,id,false,sub.equals("create"));
                case "height" -> ui.size(p);
                case "view" -> {
                    require(p,"view");
                    if(args.length<2) ui.search(p,false,"view"); else ui.show(p,resolve(args[1]),false);
                }
                case "relation","request" -> ui.relations(p,id,sub.equals("request")?1:0,0,false);
                case "admin" -> {
                    require(p,"admin");
                    String mode=args.length>1?args[1].toLowerCase(Locale.ROOT):"view";
                    if(args.length<3) ui.search(p,true,mode); else ui.manage(p,resolve(args[2]),mode);
                }
                default -> ui.show(p,resolve(args[0]),false);
            }
        });
        return true;
    }
    @Override public List<String> onTabComplete(CommandSender sender,Command cmd,String label,String[] args) {
        if(args.length==1) {
            var all=new ArrayList<>(List.of("create","edit","height","view","relation","request"));
            if(sender.hasPermission("charactercard.admin")) all.add("admin");
            if(sender.hasPermission("charactercard.reload")) all.add("reload");
            return all.stream().filter(v->v.startsWith(args[0].toLowerCase(Locale.ROOT))).toList();
        }
        if(args.length==2 && args[0].equalsIgnoreCase("admin") && sender.hasPermission("charactercard.admin"))
            return List.of("edit","reset","relation","view");
        return List.of();
    }
}
