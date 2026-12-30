package cc;

import io.papermc.paper.dialog.*;
import io.papermc.paper.registry.data.dialog.*;
import io.papermc.paper.registry.data.dialog.action.DialogAction;
import io.papermc.paper.registry.data.dialog.body.DialogBody;
import io.papermc.paper.registry.data.dialog.input.*;
import io.papermc.paper.registry.data.dialog.type.DialogType;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.JoinConfiguration;
import net.kyori.adventure.text.event.ClickCallback;
import org.bukkit.entity.Player;
import java.time.Duration;
import java.util.*;
import java.util.function.Consumer;
import static net.kyori.adventure.text.format.NamedTextColor.*;

final class Panel {
    private final CharacterCard plugin;
    private final Player p;
    private final String title;
    private final UUID token=UUID.randomUUID();
    private final List<DialogInput> inputs=new ArrayList<>();
    private final List<Component> lines=new ArrayList<>();
    private final List<ActionButton> buttons=new ArrayList<>();
    Panel(CharacterCard plugin,Player p,String title) {
        this.plugin=plugin; this.p=p; this.title=title;
    }
    Panel line(String text) {
        lines.add(Component.text(text,GRAY));
        return this;
    }
    Panel item(String label,String text) {
        lines.add(Component.text(label+"  ",GOLD)
            .append(Component.text(text.isBlank()?"未填写":text,WHITE)));
        return this;
    }
    Panel input(String key,String label,String value,int max) {
        var field=DialogInput.text(key,Component.text(label)).width(260).initial(value).maxLength(Math.max(max,value.length()));
        if(key.equals("story")) field.multiline(TextDialogInput.MultilineOptions.create(6,65));
        inputs.add(field.build());
        return this;
    }
    Panel button(String label,String permission,Runnable action) {
        return action(label,permission,r->action.run());
    }
    Panel action(String label,String permission,Consumer<DialogResponseView> action) {
        var id=p.getUniqueId();
        var click=DialogAction.customClick((reply,audience)->{
            if(audience!=p || !plugin.isEnabled() || !plugin.sessions.remove(id,token)) return;
            plugin.run(p,()->{
                plugin.require(p,permission);
                action.accept(reply);
            });
        },ClickCallback.Options.builder().uses(1).lifetime(Duration.ofMinutes(10)).build());
        buttons.add(ActionButton.create(Component.text(label,AQUA),null,145,click));
        return this;
    }
    void open() {
        var exit=ActionButton.create(Component.text("关闭",GRAY),null,145,null);
        // One text block avoids vanilla padding between individual dialog widgets.
        List<DialogBody> body=lines.isEmpty() ? List.of() :
            List.of(DialogBody.plainMessage(Component.join(JoinConfiguration.newlines(),lines),300));
        var base=DialogBase.builder(Component.text("角色卡  ·  "+title,GOLD)).pause(false)
            .canCloseWithEscape(true).body(body).inputs(inputs).build();
        var type=buttons.isEmpty()?DialogType.notice(exit):DialogType.multiAction(buttons,exit,Math.min(2,buttons.size()));
        var dialog=Dialog.create(f->f.empty().base(base).type(type));
        plugin.sessions.put(p.getUniqueId(),token);
        p.showDialog(dialog);
    }
}
