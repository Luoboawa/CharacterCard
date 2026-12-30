package cc;

import cc.Store.*;
import org.bukkit.entity.Player;

import java.util.*;
import static cc.CharacterCard.has;
import static cc.Store.check;

final class Screens {
    private final CharacterCard app;
    private final Store db;
    Screens(CharacterCard app) { this.app=app; db=app.data; }
    private Panel panel(Player p,String title) { return new Panel(app,p,title); }
    private String access(Player p,UUID id,boolean admin) {
        return admin?"admin":id.equals(p.getUniqueId())?"use":"view";
    }
    private Card read(Player p,UUID id,boolean admin) {
        app.require(p,access(p,id,admin));
        var c=db.get(id);
        check(c!=null && (c.visible() || admin),"此角色卡不可用");
        return c;
    }
    void show(Player p,UUID id,boolean admin) {
        String perm=access(p,id,admin);
        app.require(p,perm);
        boolean self=id.equals(p.getUniqueId());
        if(self && !admin && db.get(id)==null) {
            var first=panel(p,"我的档案").line("你还没有创建角色。创建角色完全自愿。");
            if(has(p,"create")) first.button("创建角色","create",()->edit(p,id,false,true));
            if(has(p,"view")) first.button("查看玩家","view",()->search(p,false,"view"));
            first.open();
            return;
        }
        var c=read(p,id,admin);
        var i=c.info();
        var d=panel(p,"人物档案").item("姓名",i.name()).line("游戏账号  "+c.account());
        if(!c.visible()) d.line("此档案已停用，仅管理员可见");
        d.item("性别",i.gender()).item("年龄",i.age()).item("种族",i.race())
            .item("身高",c.cm()+" cm").item("职业",i.job()).item("人物简介",i.bio());
        var links=db.list(id,admin);
        int count=0;
        for(var l:links) {
            if(!l.accepted()) continue;
            Card other=db.get(l.other(id));
            if(other!=null && (other.visible() || admin) && count++<3) d.item(l.label(id),other.label());
        }
        d.button("背景故事",perm,()->{
            var current=read(p,id,admin);
            panel(p,"背景故事").item("姓名",current.info().name()).line(current.info().story().isBlank()?
                "暂无故事":current.info().story()).button("返回档案",perm,()->show(p,id,admin)).open();
        });
        d.button("人物关系 · "+count,perm,()->relations(p,id,0,0,admin));
        if(admin) {
            d.button("管理资料","admin",()->edit(p,id,true,false))
                .button("重置角色","admin",()->reset(p,id));
        } else if(self) {
            if(has(p,"edit")) d.button("编辑资料","edit",()->edit(p,id,false,false));
            if(has(p,"edit") && has(p,"height")) d.button("设置身高","height",()->size(p));
            if(has(p,"relation")) d.button("收到的申请 · "+links.stream().filter(l->!l.accepted()&&l.to().equals(id)).count(),
                "relation",()->relations(p,id,1,0,false));
            if(has(p,"view")) d.button("查看玩家","view",()->search(p,false,"view"));
        } else if(has(p,"relation") && db.visible(p.getUniqueId())) {
            d.button("申请建立关系","relation",()->request(p,id));
        }
        d.open();
    }
    void search(Player p,boolean admin,String mode) {
        String perm=admin?"admin":"view";
        app.require(p,perm);
        panel(p,admin?"管理角色":"查看玩家").input("account","游戏账号（非角色名）","",16)
            .action("查找",perm,r->{
                var id=app.resolve(Store.field(r.getText("account"),"游戏账号",16,true));
                if(admin) manage(p,id,mode); else show(p,id,false);
            }).open();
    }
    void manage(Player p,UUID id,String mode) {
        app.require(p,"admin");
        switch(mode) {
            case "edit" -> edit(p,id,true,false);
            case "reset" -> reset(p,id);
            case "relation" -> relations(p,id,0,0,true);
            default -> show(p,id,true);
        }
    }
    private void reset(Player p,UUID id) {
        var c=read(p,id,true);
        panel(p,"确认重置").line("删除 "+c.label()+" 的所有资料、关系及申请。此操作无法撤销。")
            .button("确认删除","admin",()->app.submit(p,()->db.reset(c),()->p.sendMessage("§a已重置角色卡")))
            .button("取消","admin",()->show(p,id,true)).open();
    }
    void edit(Player p,UUID id,boolean admin,boolean create) {
        String perm=admin?"admin":create?"create":"edit";
        app.require(p,perm);
        check(admin||id.equals(p.getUniqueId()),"无法编辑此角色");
        Card old=db.get(id);
        if(create) check(old==null && !admin,"角色卡已存在，请改用 /card edit");
        else read(p,id,admin);
        var d=panel(p,create?"创建角色":admin?"管理 "+old.account():"编辑资料");
        if(create) d.line("姓名必填，可重名。其余资料选填。");
        boolean locked=!admin && old!=null && old.named()+app.nameDelay>System.currentTimeMillis();
        if(locked) d.item("姓名",old.info().name()+"（冷却中）");
        else d.input("name","姓名 · 最多 16 字",create?"":old.info().name(),16);
        d.input("gender","性别",create?"":old.info().gender(),12)
            .input("age","年龄",create?"":old.info().age(),12)
            .input("race","种族",create?"":old.info().race(),16)
            .input("job","职业",create?"":old.info().job(),20);
        boolean setHeight=create && has(p,"height");
        if(setHeight) d.input("height","身高 · 140～210 cm","180",3);
        d.input("bio","人物简介 · 最多 20 字",create?"":old.info().bio(),20)
            .input("story","背景故事 · 最多 100 字",create?"":old.info().story(),100);
        d.action(create?"确认创建":"保存",perm,r->{
            var i=new Info(locked?old.info().name():r.getText("name"),r.getText("gender"),r.getText("age"),
                r.getText("race"),r.getText("job"),r.getText("bio"),r.getText("story"));
            if(create) {
                if(setHeight) app.require(p,"height");
                app.saveHeight(p,null,setHeight?Store.height(r.getText("height")):180,i);
            } else {
                long now=System.currentTimeMillis();
                app.submit(p,()->db.save(id,old.account(),old,i,old.cm(),admin,now,app.nameDelay),()->show(p,id,admin));
            }
        }).button("取消",admin?"admin":"use",()->show(p,id,admin)).open();
    }
    void size(Player p) {
        app.require(p,"height");
        app.require(p,"edit");
        UUID id=p.getUniqueId();
        Card old=read(p,id,false);
        Store.cooldown("身高",old.sized(),System.currentTimeMillis(),app.heightDelay);
        panel(p,"设置身高").line("确认后立即应用缩放，并开始新的身高冷却。")
            .input("height","身高 · 140～210 cm",String.valueOf(old.cm()),3)
            .action("确认设置","height",r->{
                app.require(p,"edit");
                app.saveHeight(p,old,Store.height(r.getText("height")),null);
            }).button("取消","use",()->show(p,id,false)).open();
    }
    private void request(Player p,UUID id) {
        app.require(p,"relation");
        UUID me=p.getUniqueId();
        var sender=read(p,me,false);
        var target=read(p,id,false);
        check(!id.equals(me),"无法与自己建立关系");
        check(target.receive(),"对方已关闭关系申请");
        check(db.list(me,false).stream().noneMatch(l->l.involves(id)),"你们已有关系或待处理的申请");
        panel(p,"建立人物关系").line("对方为 "+target.label())
            .input("a","对方是我的（例如妹妹）","",12)
            .input("b","我是对方的（例如姐姐）","",12)
            .input("note","申请留言 · 选填","",40)
            .action("发送申请","relation",r->{
                app.require(p,"view");
                String a=r.getText("a"), b=r.getText("b"), note=r.getText("note");
                app.submit(p,()->{
                    check(db.get(id)==target && db.get(me)==sender,"资料已更新，请重新申请");
                    db.request(me,id,a,b,note,System.currentTimeMillis(),app.requestDelay);
                },()->{
                    p.sendMessage("§a申请已发送");
                    app.tell(id,"你有新的关系申请，使用 /card request 查看");
                });
            }).button("取消","view",()->show(p,id,false)).open();
    }

    void relations(Player p,UUID owner,int tab,int page,boolean admin) {
        String perm=access(p,owner,admin);
        Card card=read(p,owner,admin);
        boolean self=owner.equals(p.getUniqueId());
        boolean manage=admin || (self && has(p,"relation"));
        check(tab==0 || manage,"无法查看他人的关系申请");
        var rows=db.list(owner,admin).stream().filter(l->switch(tab) {
            case 1 -> !l.accepted() && l.to().equals(owner);
            case 2 -> !l.accepted() && l.from().equals(owner);
            default -> l.accepted();
        }).toList();
        int pages=Math.max(1,(rows.size()+7)/8);
        int current=Math.clamp(page,0,pages-1);
        var d=panel(p,List.of("人物关系","收到的申请","发出的申请").get(tab))
            .line(card.label()+"   "+(current+1)+" / "+pages);
        if(rows.isEmpty()) d.line("暂无记录");
        for(var l:rows.subList(current*8,Math.min(current*8+8,rows.size()))) {
            var other=db.get(l.other(owner));
            if(other!=null) d.button(l.label(owner)+" · "+other.info().name(),perm,
                ()->detail(p,owner,l,tab,current,admin));
        }
        if(current>0) d.button("上一页",perm,()->relations(p,owner,tab,current-1,admin));
        if(current+1<pages) d.button("下一页",perm,()->relations(p,owner,tab,current+1,admin));
        if(manage) {
            if(tab!=0) d.button("关系列表",perm,()->relations(p,owner,0,0,admin));
            if(tab!=1) d.button("收到的申请",perm,()->relations(p,owner,1,0,admin));
            if(tab!=2) d.button("发出的申请",perm,()->relations(p,owner,2,0,admin));
            if(!admin) {
                if(has(p,"view")) d.button("查找玩家","view",()->search(p,false,"view"));
                d.button(card.receive()?"停止接收申请":"允许接收申请","relation",()->
                    app.submit(p,()->db.toggle(card),()->relations(p,owner,tab,current,false)));
            }
        }
        d.button("返回档案",perm,()->show(p,owner,admin)).open();
    }
    private void detail(Player p,UUID owner,Link l,int tab,int page,boolean admin) {
        String perm=access(p,owner,admin);
        var source=read(p,owner,admin);
        UUID actor=p.getUniqueId();
        boolean self=actor.equals(owner);
        check(db.link(l.id())==l && (admin || l.accepted() || (self && has(p,"relation"))),"此记录已失效");
        UUID id=l.other(owner);
        var other=db.get(id);
        check(other!=null && (admin || other.visible()),"此角色卡不可用");
        var d=panel(p,l.accepted()?"关系详情":"关系申请").line(source.label()+"  ↔  "+other.label())
            .item("对方是"+(admin?"该角色":"我")+"的",l.label(owner))
            .item((admin?"该角色":"我")+"是对方的",l.label(id));
        if(!l.note().isBlank()) d.item("留言",l.note());
        if(admin || has(p,"view")) d.button("对方档案",admin?"admin":"view",()->show(p,id,admin));
        Runnable back=()->relations(p,owner,tab,page,admin);
        if(admin || (self && has(p,"relation"))) {
            String manage=admin?"admin":"relation";
            if(!admin && !l.accepted() && actor.equals(l.to()))
                d.button("同意","relation",()->app.submit(p,()->db.decide(actor,l,true,false),()->{
                    app.tell(id,"关系申请已通过"); back.run();
                }));
            String remove=l.accepted()?"解除关系":admin?"删除申请":l.from().equals(owner)?"撤回":"拒绝";
            d.button(remove,manage,()->panel(p,remove).line("确认"+remove+"？")
                .button("确认",manage,()->app.submit(p,()->db.decide(actor,l,false,admin),back))
                .button("取消",perm,back).open());
            if(!admin && !l.accepted() && actor.equals(l.to())) d.button("暂时忽略",perm,back);
        }
        d.button("返回",perm,back).open();
    }
}
