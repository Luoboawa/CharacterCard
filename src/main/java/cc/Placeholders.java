package cc;

import me.clip.placeholderapi.expansion.PlaceholderExpansion;
import org.bukkit.OfflinePlayer;
import java.util.Locale;

final class Placeholders extends PlaceholderExpansion {
    private final CharacterCard plugin;
    Placeholders(CharacterCard plugin) { this.plugin=plugin; }
    public String getIdentifier() { return "character"; }
    public String getAuthor() { return "CharacterCard"; }
    public String getVersion() { return "1.0.1"; }
    public boolean persist() { return true; }
    public String onRequest(OfflinePlayer player,String key) {
        if(player==null) return "";
        var c=plugin.data.get(player.getUniqueId());
        if(c==null || !c.visible()) return "";
        var i=c.info();
        return switch(key.toLowerCase(Locale.ROOT)) {
            case "name" -> i.name();
            case "gender" -> i.gender();
            case "age" -> i.age();
            case "height" -> String.valueOf(c.cm());
            case "job","profession" -> i.job();
            case "race" -> i.race();
            case "description","bio" -> i.bio();
            case "story" -> i.story();
            case "id" -> c.id().toString();
            default -> null;
        };
    }
}
