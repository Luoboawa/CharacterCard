import java.util.*;
import java.util.concurrent.*;
import java.util.function.Consumer;
import java.util.logging.Logger;
import java.nio.file.*;
import java.net.*;
import java.io.File;
import static org.mockito.Mockito.*;
import org.bukkit.Bukkit;
import org.bukkit.attribute.Attribute;
import org.bukkit.craftbukkit.CraftServer;
import org.bukkit.craftbukkit.CraftRegistry;
import org.bukkit.entity.Player;
import org.bukkit.plugin.PluginDescriptionFile;
import org.bukkit.plugin.java.JavaPlugin;
import io.papermc.paper.plugin.provider.classloader.*;
import io.papermc.paper.threadedregions.scheduler.*;
import io.papermc.paper.dialog.PaperDialog;
import net.minecraft.core.*;
import net.minecraft.core.registries.*;
import net.minecraft.server.dialog.*;
import net.minecraft.server.dialog.action.CustomAll;
import io.papermc.paper.adventure.providers.ClickCallbackProviderImpl;

public class DialogTest extends URLClassLoader implements ConfiguredPluginClassLoader {
    static final File jar=new File("build/CharacterCard-1.0.1.jar");
    static final Logger logger=Logger.getLogger("Check");
    static CraftServer server;
    static File folder;
    static JavaPlugin plugin;
    final PluginDescriptionFile meta;
    DialogTest() throws Exception {
        super(new URL[]{jar.toURI().toURL()});
        meta=new PluginDescriptionFile(findResource("plugin.yml").openStream());
    }
    public PluginDescriptionFile getConfiguration(){return meta;}
    public JavaPlugin getPlugin(){return plugin;}
    public PluginClassLoaderGroup getGroup(){return null;}
    public void init(JavaPlugin p){ plugin=p; p.init(server,meta,folder,jar,this,meta,logger); }
    public Class<?> loadClass(String name,boolean resolve,boolean checkGlobal,boolean checkLibraries) throws ClassNotFoundException {
        return super.loadClass(name,resolve);
    }
    static RegistryAccess.Frozen access;
    static final BlockingQueue<MultiActionDialog> shown=new LinkedBlockingQueue<>();
    static Player player;
    static Runnable tick;
    static boolean allowed=true;
    static Runnable setup=()->{}, after=()->{};
    static MultiActionDialog next() throws Exception {
        var v=shown.poll(4,TimeUnit.SECONDS);
        if(v==null) throw new AssertionError("no dialog");
        return v;
    }
    static void command(String... args) {plugin.onCommand(player,null,"card",args);}
    static void click(MultiActionDialog menu,int index,Map<String,String> fields) {
        var custom=(CustomAll)menu.actions().get(index).action().orElseThrow();
        var tag=custom.additions().orElseThrow().copy();
        fields.forEach(tag::putString);
        ClickCallbackProviderImpl.DIALOG_CLICK_MANAGER.handleQueue(1);
        ClickCallbackProviderImpl.DIALOG_CLICK_MANAGER.tryRunCallback(player,custom.id(),Optional.of(tag));
    }
    public static void main(String[] args) throws Exception {
        try { test(); } catch(Throwable t){logger.log(java.util.logging.Level.SEVERE,"TEST",t); System.exit(1);}
    }
    static void test() throws Exception {
        net.minecraft.SharedConstants.tryDetectVersion();
        net.minecraft.server.Bootstrap.bootStrap();
        server=mock(CraftServer.class);
        var dedicated=mock(net.minecraft.server.dedicated.DedicatedServer.class);
        when(server.getServer()).thenReturn(dedicated);
        when(server.getLogger()).thenReturn(logger);
        when(server.getBukkitVersion()).thenReturn("26.4");
        when(server.getName()).thenReturn("Shiroha");
        when(server.getVersion()).thenReturn("26.4");
        when(server.getPluginManager()).thenReturn(mock(org.bukkit.plugin.PluginManager.class));
        Bukkit.setServer(server);
        var world=net.minecraft.data.registries.VanillaRegistries.createWorldLookup();
        var dialogs=new MappedRegistry<>(Registries.DIALOG,com.mojang.serialization.Lifecycle.stable());
        world.lookupOrThrow(Registries.DIALOG).listElements().forEach(h->dialogs.register(h.key(),h.value(),RegistrationInfo.BUILT_IN));
        var regs=new ArrayList<Registry<?>>();
        BuiltInRegistries.REGISTRY.forEach(regs::add);
        regs.add(dialogs.freeze());
        access=new RegistryAccess.ImmutableRegistryAccess(regs).freeze();
        when(dedicated.registryAccess()).thenReturn(access);
        CraftRegistry.setMinecraftRegistry(access);
        io.papermc.paper.registry.PaperRegistryAccess.instance().registerRegistry(dialogs);
        folder=Files.createTempDirectory("cc-smoke").toFile();
        player=mock(Player.class);
        when(player.getUniqueId()).thenReturn(UUID.randomUUID());
        when(player.getName()).thenReturn("TestPlayer");
        when(player.isOnline()).thenReturn(true);
        when(player.hasPermission(anyString())).thenAnswer(i->allowed || !i.getArgument(0).equals("charactercard.use"));
        var scheduler=mock(EntityScheduler.class);
        when(player.getScheduler()).thenReturn(scheduler);
        doAnswer(i->{i.<Consumer<ScheduledTask>>getArgument(1).accept(null); return null;})
            .when(scheduler).run(any(),any(),isNull());
        doAnswer(i->{tick=()->i.<Consumer<ScheduledTask>>getArgument(1).accept(null);return null;})
            .when(scheduler).runAtFixedRate(any(),any(),isNull(),anyLong(),anyLong());
        doAnswer(i->{logger.info("message "+i.getArgument(0));return null;}).when(player).sendMessage(anyString());
        doAnswer(i->{
            var h=PaperDialog.bukkitToMinecraftHolder(i.getArgument(0));
            var buf=new net.minecraft.network.RegistryFriendlyByteBuf(io.netty.buffer.Unpooled.buffer(),access);
            try {
                Dialog.STREAM_CODEC.encode(buf,h);
                MultiActionDialog d=(MultiActionDialog)Dialog.STREAM_CODEC.decode(buf).value();
                logger.info("DIALOG "+d.common().title().getString()+" inputs="+d.common().inputs().size()+" actions="+d.actions().size());
                shown.add(d);
            }finally { buf.release(); }
            return null;
        }).when(player).showDialog(any(net.kyori.adventure.dialog.DialogLike.class));
        var scale=new org.bukkit.craftbukkit.attribute.CraftAttributeInstance(
            new net.minecraft.world.entity.ai.attributes.AttributeInstance(net.minecraft.world.entity.ai.attributes.Attributes.SCALE,x->{}),Attribute.SCALE);
        when(player.getAttribute(Attribute.SCALE)).thenReturn(scale);
        doReturn(List.of(player)).when(server).getOnlinePlayers();
        var loader=new DialogTest();
        loader.loadClass(loader.meta.getMain()).getConstructor().newInstance();
        setup.run();
        plugin.setEnabled(true);
        try {
            Thread.sleep(600); tick.run(); Thread.sleep(200);
            command(); click(next(),0,Map.of());
            var create=next();
            if(create.common().inputs().size()!=8 || create.common().inputs().stream().anyMatch(i->i.key().equals("role"))) throw new AssertionError();
            click(create,0,Map.of("name","人物一","height","162","job","教师","bio","人物简介","story","背景故事"));
            var card=next();
            if(!card.common().title().getString().equals("角色卡  ·  人物档案") || card.common().body().size()!=1)
                throw new AssertionError("Expected one compact card text block");
            var text=((net.minecraft.server.dialog.body.PlainMessage)card.common().body().getFirst()).contents().getString();
            if(!text.lines().toList().equals(List.of("姓名  人物一","游戏账号  TestPlayer","性别  未填写",
                "年龄  未填写","种族  未填写","身高  162 cm","职业  教师","人物简介  人物简介")))
                throw new AssertionError(text);
            logger.info("PASS compact card, eight lines, no role field");
            if(Math.abs(scale.getValue()-0.9)>0.00001)throw new AssertionError(scale.getValue());
            click(card,0,Map.of());next();
            scale.setBaseValue(1.3);
            tick.run();
            command("edit");
            var edit=next();
            if(edit.common().inputs().size()!=6 || edit.common().inputs().stream().anyMatch(i->i.key().equals("role"))) throw new AssertionError();
            click(edit,0,Map.of("job","学生","bio","更改简介"));
            next();
            if(Math.abs(scale.getValue()-1.17)>0.00001)throw new AssertionError(scale.getValue());
            command("relation");next();
            command("request");next();
            allowed=false; tick.run();
            if(Math.abs(scale.getValue()-1.3)>0.00001)throw new AssertionError(scale.getValue());
            allowed=true; tick.run();
            if(Math.abs(scale.getValue()-1.3)>0.00001)throw new AssertionError(scale.getValue());
            after.run();
            logger.info("PASS create, story, edit, relationships, permissions, external scale");
        } finally {plugin.setEnabled(false); loader.close();}
    }
}
