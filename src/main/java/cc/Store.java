package cc;

import java.sql.*;
import java.util.*;
import java.util.concurrent.ConcurrentHashMap;


/** Only the single database worker mutates records. Readers see immutable values. */
final class Store implements AutoCloseable {
    record Info(String name, String gender, String age, String race, String job, String bio, String story) {
        Info {
            name = field(name, "姓名", 16, true);
            gender = field(gender, "性别", 12, false);
            age = field(age, "年龄", 12, false);
            race = field(race, "种族", 16, false);
            job = field(job, "职业", 20, false);
            bio = field(bio, "人物简介", 20, false);
            story = field(story, "背景故事", 100, false);
        }
    }
    static String field(String value, String label, int max, boolean required) {
        String s = Objects.requireNonNullElse(value, "").strip();
        if (required && s.isBlank()) throw new IllegalArgumentException("请填写" + label);
        if (s.codePointCount(0,s.length()) > max) throw new IllegalArgumentException(label+"最多 "+max+" 字");
        if (s.codePoints().anyMatch(c -> c == '§' || Character.getType(c) == Character.FORMAT ||
              Character.getType(c) == Character.SURROGATE || ((Character.isISOControl(c) || c == 0x2028 || c == 0x2029)
              && !(c == 10 && label.equals("背景故事"))))) throw new IllegalArgumentException(label+"中含有不允许的控制字符");
        return s;
    }
    static int height(String value) {
        String s = value == null ? "" : value.strip();
        if (s.matches("[0-9]{3}")) {
            int n = Integer.parseInt(s);
            if (n >= 140 && n <= 210) return n;
        }
        throw new IllegalArgumentException("身高须为 140～210 的整数，单位为厘米");
    }
    record Card(UUID id, String account, Info info, int cm, long named, long sized,
                boolean receive, boolean visible, long sent) {
        String label() { return info.name()+" ("+account+")"; }
        Card flags(String account, boolean receive, boolean visible, long sent) {
            return new Card(id,account,info,cm,named,sized,receive,visible,sent);
        }
    }
    record Link(UUID id, UUID from, UUID to, String fromLabel, String toLabel, String note, boolean accepted) {
        boolean involves(UUID id) { return from.equals(id) || to.equals(id); }
        UUID other(UUID id) { return from.equals(id) ? to : from; }
        String label(UUID id) { return from.equals(id) ? fromLabel : toLabel; }
    }
    private final Map<UUID,Card> cards = new ConcurrentHashMap<>();
    private final Map<UUID,Link> links = new ConcurrentHashMap<>();
    private Connection db;
    private volatile boolean ready;

    void open(String location) throws Exception {
        Class.forName("org.sqlite.JDBC");
        db = DriverManager.getConnection("jdbc:sqlite:"+location);
        try (Statement s = db.createStatement()) {
            s.execute("PRAGMA foreign_keys=ON");
            s.execute("PRAGMA busy_timeout=5000");
            s.execute("CREATE TABLE IF NOT EXISTS cards (id TEXT PRIMARY KEY,account TEXT,name TEXT,gender TEXT,age TEXT,race TEXT,job TEXT,bio TEXT,story TEXT,cm INTEGER,named INTEGER,sized INTEGER,receive INTEGER,visible INTEGER,sent INTEGER)");
            s.execute("CREATE TABLE IF NOT EXISTS links (id TEXT PRIMARY KEY,src TEXT REFERENCES cards(id) ON DELETE CASCADE,dst TEXT REFERENCES cards(id) ON DELETE CASCADE,a TEXT,b TEXT,note TEXT,accepted INTEGER)");
            s.execute("CREATE UNIQUE INDEX IF NOT EXISTS link_pair ON links(min(src,dst),max(src,dst))");
            try(ResultSet r=s.executeQuery("SELECT * FROM cards")) {
                while(r.next()) {
                    UUID id=UUID.fromString(r.getString(1));
                    // v1.0.0 databases have an extra column between age and race.
                    var info=new Info(r.getString("name"),r.getString("gender"),r.getString("age"),
                        r.getString("race"),r.getString("job"),r.getString("bio"),r.getString("story"));
                    cards.put(id,new Card(id,r.getString("account"),info,r.getInt("cm"),r.getLong("named"),r.getLong("sized"),
                        r.getBoolean("receive"),r.getBoolean("visible"),r.getLong("sent")));
                }
            }
            try(ResultSet r=s.executeQuery("SELECT * FROM links")) {
                while(r.next()) {
                    UUID id=UUID.fromString(r.getString(1));
                    links.put(id,new Link(id,UUID.fromString(r.getString(2)),UUID.fromString(r.getString(3)),
                        r.getString(4),r.getString(5),r.getString(6),r.getBoolean(7)));
                }
            }
        }
        ready=true;
    }
    boolean ready() { return ready; }
    Card get(UUID id) { return cards.get(id); }
    Card find(String account) {
        return cards.values().stream().filter(c->c.account.equalsIgnoreCase(account)).findFirst().orElse(null);
    }
    boolean visible(UUID id) { var c=get(id); return c!=null && c.visible; }
    List<Link> list(UUID owner, boolean admin) {
        return links.values().stream().filter(l->l.involves(owner))
            .filter(l->admin || (visible(l.from) && visible(l.to)))
            .sorted(Comparator.comparing(Link::id)).toList();
    }
    Link link(UUID id) { return links.get(id); }
    private void exec(String sql, Object... args) throws SQLException {
        try(PreparedStatement q=db.prepareStatement(sql)) {
            for(int i=0;i<args.length;i++) q.setObject(i+1,args[i] instanceof UUID ? args[i].toString() : args[i]);
            q.executeUpdate();
        }
    }
    private void write(Card c) throws SQLException {
        Info i=c.info;
        exec("""
            INSERT INTO cards(id,account,name,gender,age,race,job,bio,story,cm,named,sized,receive,visible,sent)
            VALUES(?,?,?,?,?,?,?,?,?,?,?,?,?,?,?)
            ON CONFLICT(id) DO UPDATE SET account=excluded.account,name=excluded.name,gender=excluded.gender,
            age=excluded.age,race=excluded.race,job=excluded.job,bio=excluded.bio,
            story=excluded.story,cm=excluded.cm,named=excluded.named,sized=excluded.sized,
            receive=excluded.receive,visible=excluded.visible,sent=excluded.sent
            """, c.id,c.account,i.name,i.gender,i.age,i.race,i.job,i.bio,i.story,c.cm,c.named,c.sized,c.receive,c.visible,c.sent);
    }
    private Card put(Card c) throws SQLException { write(c); cards.put(c.id,c); return c; }

    static void check(boolean ok,String message) {
        if (!ok) throw new IllegalArgumentException(message);
    }
    static void cooldown(String what,long last,long now,long interval) {
        long left=last+interval-now;
        if (last>0 && left>0) throw new IllegalArgumentException(what+"还需等待 "+((left+59_999)/60_000)+" 分钟");
    }
    private void current(UUID id, Card expected) {
        check(get(id)==expected,"档案已更新，请重新打开");
    }
    Card save(UUID id,String account,Card expected,Info info,int cm,boolean admin,long now,long interval) throws SQLException {
        current(id,expected);
        if (expected==null) {
            height(""+cm);
            return put(new Card(id,account,info,cm,now,now,true,true,0));
        }
        var old=expected;
        check(admin || old.visible,"角色卡已停用");
        boolean renamed=!old.info.name.equals(info.name);
        if (renamed && !admin) cooldown("姓名",old.named,now,interval);
        return put(new Card(id,old.account,info,old.cm,renamed?now:old.named,old.sized,old.receive,old.visible,old.sent));
    }
    Card resize(Card old,int cm,long now,long interval) throws SQLException {
        current(old.id,old);
        check(old.visible,"角色卡已停用");
        height(""+cm);
        cooldown("身高",old.sized,now,interval);
        return put(new Card(old.id,old.account,old.info,cm,old.named,now,old.receive,old.visible,old.sent));
    }
    void presence(UUID id,String account,boolean allowed) throws SQLException {
        var c=get(id);
        if (c!=null && (!c.account.equals(account) || c.visible!=allowed))
            put(c.flags(account,c.receive,allowed,c.sent));
    }
    void toggle(Card c) throws SQLException {
        current(c.id,c);
        put(c.flags(c.account,!c.receive,c.visible,c.sent));
    }
    void reset(Card c) throws SQLException {
        current(c.id,c);
        exec("DELETE FROM cards WHERE id=?",c.id);
        cards.remove(c.id);
        links.values().removeIf(l->l.involves(c.id));
    }
    Link request(UUID from,UUID to,String a,String b,String message,long now,long interval) throws SQLException {
        check(!from.equals(to) && visible(from) && visible(to),"双方都需要可用的角色卡");
        Card sender=get(from);
        check(get(to).receive,"对方已关闭关系申请");
        check(links.values().stream().noneMatch(l->l.involves(from)&&l.involves(to)),"双方已经是关联角色或有待处理的申请");
        cooldown("发送申请",sender.sent,now,interval);
        var l=new Link(UUID.randomUUID(),from,to,field(a,"对方称呼",12,true),field(b,"我的称呼",12,true),
            field(message,"留言",40,false),false);
        Card newer=sender.flags(sender.account,sender.receive,sender.visible,now);
        db.setAutoCommit(false);
        try {
            exec("INSERT INTO links VALUES(?,?,?,?,?,?,0)",l.id,from,to,l.fromLabel,l.toLabel,l.note);
            write(newer);
            db.commit();
        } catch(SQLException e) {
            db.rollback();
            throw e;
        } finally { db.setAutoCommit(true); }
        cards.put(from,newer);
        links.put(l.id,l);
        return l;
    }
    void decide(UUID actor,Link l,boolean accept,boolean admin) throws SQLException {
        check(links.get(l.id)==l,"该关系或申请已发生变化");
        check((admin && !accept) || (l.involves(actor) && visible(l.from) && visible(l.to)),"无法处理该关系");
        if (accept) {
            check(!l.accepted && actor.equals(l.to),"只有收件人可以接受申请");
            exec("UPDATE links SET accepted=1,note='' WHERE id=?",l.id);
            links.put(l.id,new Link(l.id,l.from,l.to,l.fromLabel,l.toLabel,"",true));
        } else {
            exec("DELETE FROM links WHERE id=?",l.id);
            links.remove(l.id);
        }
    }
    public void close() throws SQLException {
        ready=false;
        if (db!=null) db.close();
    }
}
