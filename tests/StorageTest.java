package cc;

import cc.Store.*;
import java.nio.file.*;
import java.util.*;
import java.util.concurrent.TimeUnit;

public class StorageTest {
    interface Step {void run() throws Exception;}
    static void denied(Step work) throws Exception {
        try {work.run();} catch(IllegalArgumentException ok) {return;}
        throw new AssertionError("Expected invalid operation");
    }
    static void ok(boolean v) {if(!v) throw new AssertionError();}
    static Info info(String name,String bio,String story) {
        return new Info(name,"自定义","未知","精灵","诗人",bio,story);
    }
    static void upgrade() throws Exception {
        Path db=Files.createTempFile("cc-old-", ".db");
        String url="jdbc:sqlite:"+db;
        UUID id=UUID.randomUUID();
        try(var con=java.sql.DriverManager.getConnection(url); var s=con.createStatement()) {
            s.execute("CREATE TABLE cards (id TEXT PRIMARY KEY,account TEXT,name TEXT,gender TEXT,age TEXT,role TEXT,race TEXT,job TEXT,bio TEXT,story TEXT,cm INTEGER,named INTEGER,sized INTEGER,receive INTEGER,visible INTEGER,sent INTEGER)");
            s.execute("INSERT INTO cards VALUES('"+id+"','Test','星','自定义','未知','旧称呼','精灵','诗人','简介','故事',166,44,55,1,1,0)");
        }
        try(var s=new Store()) {
            s.open(db.toString());
            var old=s.get(id);
            ok(old.info().equals(info("星","简介","故事")) && old.cm()==166 && old.sized()==55 && old.named()==44);
            s.save(id,"Test",old,info("星","新简介","故事"),166,false,100,0);
            s.save(UUID.randomUUID(),"New",null,info("月","",""),179,false,100,0);
        }
        try(var s=new Store()) {
            s.open(db.toString());
            ok(s.get(id).info().equals(info("星","新简介","故事")) && s.find("New").cm()==179);
        }
        try(var con=java.sql.DriverManager.getConnection(url); var s=con.createStatement();
            var r=s.executeQuery("SELECT role FROM cards WHERE account='Test'")) {
            ok(r.next() && "旧称呼".equals(r.getString(1)));
        }
        Files.delete(db);
        System.out.println("PASS 1.0.0 upgrade, preserved legacy column, new and edited cards");
    }
    public static void main(String[] args) throws Exception {
        upgrade();
        long day=TimeUnit.HOURS.toMillis(24), t=1_800_000_000_000L;
        Path db=Files.createTempFile("cardtest-", ".db");
        var a=UUID.randomUUID(); var b=UUID.randomUUID(); var c=UUID.randomUUID();
        var orig=info("重复姓名","介".repeat(20),"故".repeat(100));
        var change=info("新姓名","介绍","故事");
        denied(()->info("x","介".repeat(21),""));
        denied(()->info("x","","故".repeat(101)));
        denied(()->info(" ","",""));
        denied(()->info("a§c","",""));
        for(String cm : List.of("139","211","1.8","NaN","185cm")) denied(()->Store.height(cm));
        Link req;
        try(var s=new Store()) {
            s.open(db.toString());
            Card first=s.save(a,"Alice",null,orig,140,false,t,day);
            s.save(b,"Bob",null,orig,210,false,t,day);
            s.save(c,"Cat",null,orig,180,false,t,day);
            denied(()->s.save(a,"Alice",null,orig,140,false,t,day));
            denied(()->s.save(a,"Alice",first,change,160,false,t+day-1,day));
            denied(()->s.resize(first,170,t+day-1,day));
            var n=s.save(a,"Alice",first,change,150,false,t+day,day);
            ok(n.cm()==140 && n.sized()==t);
            var r=s.resize(n,155,t+day+99,day);
            ok(r.named()==t+day && r.sized()==t+day+99);
            denied(()->s.resize(n,150,t+day*3,day));
            denied(()->s.request(a,a,"朋友","朋友","",t,0));
            s.toggle(s.get(b));
            denied(()->s.request(a,b,"朋友","朋友","",t,0));
            s.toggle(s.get(b));
            req=s.request(a,b,"妹妹","姐姐","你好",t,60000);
            denied(()->s.request(a,c,"朋友","朋友","",t+59999,60000));
            denied(()->s.request(b,a,"妹妹","姐姐","",t,0));
            denied(()->s.decide(a,req,true,false));
            denied(()->s.decide(c,req,true,false));
        }
        try(var s=new Store()) {
            s.open(db.toString());
            ok(s.get(b).info().equals(orig) && s.get(a).cm()==155);
            var invite=s.link(req.id());
            ok(invite.equals(req));
            s.decide(b,invite,true,false);
            denied(()->s.decide(b,invite,true,false));
            Link l=s.link(req.id());
            ok(l.accepted() && l.label(a).equals("妹妹") && l.label(b).equals("姐姐"));
            s.presence(a,"AliceNew",false);
            ok(!s.visible(a) && s.list(b,false).isEmpty() && s.list(b,true).size()==1);
            s.presence(a,"AliceNew",true);
            s.decide(b,l,false,false);
            ok(s.list(a,false).isEmpty());
            var pending=s.request(b,a,"朋友","朋友","",t,0);
            s.decide(b,pending,false,false);
            s.request(b,a,"家人","家人","",t+1,0);
            s.reset(s.get(a));
        }
        try(var s=new Store()) {
            s.open(db.toString());
            ok(s.get(a)==null && s.list(b,true).isEmpty() && s.get(b)!=null);
        }
        Files.delete(db);
        System.out.println("PASS SQLite, limits, duplicate names, separate cooldowns, relation permissions, restart, reset");
    }
}
