package egg.client.chess;

import egg.client.render.GuiOverlays;
import egg.client.render.msdf.Draw2DProcessor;
import egg.client.render.msdf.Fonts;
import egg.client.render.msdf.pipeline.DrawBatcher;
import egg.client.util.InputAccess;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import java.util.ArrayList;
import java.util.List;

public final class ChessScreen extends Screen {
    private static final int PAPER=0xFFFAF6E9, MUTED=0xFFA8BBC3, MINT=0xFF96E4C4, INK=0xFF101D27;
    private static final Draw2DProcessor DRAW=Draw2DProcessor.INSTANCE;
    private static final Identifier[] ART=new Identifier[128];
    static {
        for(char p:"kqrbnpKQRBNP".toCharArray())
            ART[p]=Identifier.fromNamespaceAndPath("egg","textures/chess/"+(Character.isUpperCase(p)?"w":"b")+Character.toLowerCase(p)+".png");
    }
    private record Button(float x,float y,float w,float h,Runnable action){
        boolean hit(double px,double py){return px>=x && px<x+w && py>=y && py<y+h;}
    }
    private final List<Button> buttons=new ArrayList<>();
    private Board game=new Board();
    private Room room;
    private boolean flip;
    private int selected=-1, promote=-1;
    private float scale,left,top,mx,my;
    private String message="";
    private long messageUntil;
    private Runnable confirm;
    private String question;
    private static final int CELL=35, X=22,Y=24;

    public ChessScreen(){super(Component.literal("Chess"));}
    @Override public boolean isPauseScreen(){return false;}
    @Override public void extractBackground(GuiGraphicsExtractor g,int x,int y,float dt){}
    @Override public void tick(){
        if(room!=null){
            room.tick(game);
            if(!game.result.isEmpty())selected=promote=-1;
        }
    }
    @Override public void removed(){
        if(room!=null){room.close();room=null;reset();}
        confirm=null;
        selected=promote=-1;
        buttons.clear();
        super.removed();
    }
    @Override public void onClose(){
        if(confirm!=null){confirm=null;buttons.clear();return;}
        if(promote>=0){promote=-1;buttons.clear();return;}
        if(room!=null && game.result.isEmpty()){
            buttons.clear();
            ask("Выйти из комнаты?",()->minecraft.gui.setScreen(null));
        }
        else minecraft.gui.setScreen(null);
    }
    private void reset(){game=new Board();selected=promote=-1;flip=false;messageUntil=0;}
    private void ask(String title,Runnable action){question=title;confirm=action;}
    private void notifyUser(String text){message=text;messageUntil=System.currentTimeMillis()+3100;}
    private void connect(boolean host) {
        try {
            String code=host?Room.createCode():minecraft.keyboardHandler.getClipboard().strip();
            Room next=new Room(code,host);
            reset();room=next;flip=!host;
            room.start(game);
            if(host)copy();
        }catch(IllegalArgumentException ex){notifyUser("Проверь код в буфере");}
    }
    private void copy(){minecraft.keyboardHandler.setClipboard(room.code);notifyUser("Код скопирован");}
    private void startOnline(boolean host){
        if(game.ply>0 && game.result.isEmpty())ask("Завершить партию?",()->connect(host));
        else connect(host);
    }
    private boolean turn(){return game.result.isEmpty() && (room==null || (room.ready() && game.white==room.host));}
    private void clickSquare(int i) {
        if(!turn())return;
        if(selected==i){selected=-1;return;}
        if(selected>=0 && turn() && game.legal(selected,i)){
            if(game.promotes(selected,i))promote=i;
            else move(i,"");
        }else selected=game.cells[i]!='.' && Character.isUpperCase(game.cells[i])==game.white?i:-1;
    }
    private void move(int i,String choice){
        if(turn() && game.play(Board.square(selected)+Board.square(i)+choice) && room!=null)room.tick(game);
        selected=promote=-1;
    }
    private void box(float x,float y,float w,float h,float r,int color){
        DRAW.drawRect(null,left+x*scale,top+y*scale,w*scale,h*scale,r*scale,color);
    }
    private void text(String str,float x,float y,float size,int color){
        Fonts.b.a(null,str,left+x*scale,top+y*scale-Fonts.b.a(size*scale)*.5f,size*scale,color);
    }
    private void center(String str,float x,float y,float size,int color){
        text(str,x-Fonts.b.a(str,size)*.5f,y,size,color);
    }
    private void piece(char p,float x,float y,float size) {
        DRAW.a(null,ART[p],left+x*scale,top+y*scale,size*scale,size*scale,0,0xFFFFFFFF);
    }
    private void button(String label,float x,float y,float w,float h,boolean primary,Runnable action){
        Button b=new Button(x,y,w,h,action);buttons.add(b);
        boolean hot=b.hit(mx,my);
        box(x,y,w,h,6,primary?(hot?0xFFBEF5DA:MINT):(hot?0xFF334855:0xFF233441));
        center(label,x+w/2,y+h/2,Math.min(10,(w-8)*10/Math.max(1,Fonts.b.a(label,10))),primary?INK:PAPER);
    }
    @Override public boolean mouseClicked(MouseButtonEvent event,boolean twice){
        if(InputAccess.legacyMouseButton(event.button())!=0 || scale<=0)return false;
        double x=(event.x()-left)/scale,y=(event.y()-top)/scale;
        for(Button b:buttons)if(b.hit(x,y)){b.action.run();buttons.clear();return true;}
        if(confirm==null && promote<0 && x>=X && x<X+280 && y>=Y && y<Y+280){
            clickSquare(square((int)(x-X)/CELL,(int)(y-Y)/CELL));
        }
        return true;
    }
    private int square(int col,int row){return flip?row*8+7-col:(7-row)*8+col;}
    @Override public void extractRenderState(GuiGraphicsExtractor g,int x,int y,float dt){
        GuiOverlays.beforeGui(g,()->{
            if(minecraft.gui.screen()!=this)return;
            scale=Math.min(1.65f,Math.min((width-12)/486f,(height-12)/328f));
            if(scale<=0)return;
            left=(width-486*scale)/2;top=(height-328*scale)/2;
            mx=(x-left)/scale;my=(y-top)/scale;
            buttons.clear();
            DRAW.drawRect(null,0,0,width,height,0,0xB6071018);
            box(0,0,486,328,14,0xFB101D27);
            box(315,0,171,328,14,0xFF14232F);
            drawBoard();
            panel();
            DrawBatcher.flushPending();
            if(confirm!=null || promote>=0)modal();
        });
    }
    private void drawBoard(){
        int check=game.check()?game.king(game.white):-1;
        String last=game.ply==0?"":game.moves.getLast();
        int a=last.isEmpty()?-1:Board.index(last,0),b=last.isEmpty()?-1:Board.index(last,2);
        for(int i=0;i<8;i++){
            center(""+(char)('a'+(flip?7-i:i)),X+i*CELL+17.5f,315,9,MUTED);
            center(""+(flip?i+1:8-i),11,Y+i*CELL+17.5f,9,MUTED);
        }
        text(flip?"Вверху · Белые":"Вверху · Чёрные",X,12,9,MUTED);
        String bottom=flip?"Чёрные":"Белые";
        text("Внизу · "+bottom,X+280-Fonts.b.a("Внизу · "+bottom,9),12,9,MUTED);
        for(int row=0;row<8;row++)for(int col=0;col<8;col++){
            int i=square(col,row);
            float x=X+col*CELL,y=Y+row*CELL;
            boolean pale=(row+col)%2==0;
            int color=pale?0xFFDCE4DB:0xFF64888A;
            if(i==a || i==b)color=pale?0xFFCEE69B:0xFF9FBF75;
            if(i==selected)color=0xFF6EDDB1;
            if(i==check)color=0xFFEF8978;
            box(x,y,CELL+.03f,CELL+.03f,0,color);
            if(mx>=x && mx<x+CELL && my>=y && my<y+CELL)box(x,y,CELL,CELL,0,0x27FFFFFF);
            if(selected>=0 && game.legal(selected,i)){
                if(game.cells[i]=='.')box(x+14,y+14,7,7,3.5f,0x94113539);
                else DRAW.drawOutline(null,left+(x+1)*scale,top+(y+1)*scale,33*scale,33*scale,8*scale,2*scale,0xE027544B);
            }
            if(game.cells[i]!='.')piece(game.cells[i],x+1,y+1,33);
        }
    }
    private void panel(){
        text("Chess",329,22,17,PAPER);
        button("×",450,11,23,22,false,this::onClose);
        text(room==null?"Локальная партия":room.status(),329,44,10,MUTED);
        box(329,58,143,28,7,0xFF0C1821);
        String status=game.white?"Ход белых":"Ход чёрных";
        if(game.check())status+=" · шах";
        if(room!=null && !room.ready())status="Ожидание";
        if(!game.result.isEmpty())status=game.result;
        center(status,400,72,Math.min(11,1340/Math.max(1,Fonts.b.a(status,10))),MINT);
        text("Ходы",329,101,10,PAPER);
        if(game.ply==0){
            text("Выбери фигуру,",329,125,10,MUTED);
            text("затем поле для хода",329,140,10,MUTED);
        }
        int first=Math.max(0,(game.ply+1)/2-5);
        for(int i=first;i*2<game.ply;i++){
            int y=121+(i-first)*15;
            text(""+(i+1),329,y,9,MUTED);
            for(int j=0;j<2 && i*2+j<game.ply;j++){
                String m=game.moves.get(i*2+j);
                text(m.substring(0,2)+"–"+m.substring(2),355+60*j,y,10,PAPER);
            }
        }
        if(room==null){
            button("Создать комнату",329,196,143,23,true,()->startOnline(true));
            button("Войти по коду из буфера",329,223,143,23,false,()->startOnline(false));
            button("Повернуть",329,250,69,23,false,()->flip=!flip);
            button("Заново",402,250,70,23,false,()->ask("Начать заново?",this::reset));
        }else{
            if(room.host)button("Скопировать код",329,196,143,23,true,this::copy);
            else button("Повернуть доску",329,196,143,23,false,()->flip=!flip);
            if(room.ready() && game.result.isEmpty())button("Сдаться",329,223,143,23,false,()->ask("Сдаться?",()->{
                if(room==null || !game.result.isEmpty())return;
                room.resigned=true;game.result="Вы сдались";room.tick(game);
            }));
            button("Выйти из комнаты",329,250,143,23,false,()->ask("Выйти из комнаты?",()->{
                room.close();room=null;reset();
            }));
        }
        if(System.currentTimeMillis()<messageUntil)center(message,400,293,10,MINT);
        else if(room!=null && room.host && !room.ready()){
            text("Отправь код другу",329,289,9,MUTED);
            text("в личном сообщении",329,303,9,MUTED);
        }else{
            text(room==null?"За одной доской или":"Игра по коду",329,289,9,MUTED);
            text(room==null?"по коду через HiveMQ":"через HiveMQ",329,303,9,MUTED);
        }
    }
    private void modal(){
        buttons.clear();
        box(0,0,486,328,14,0x99061017);
        box(130,117,226,94,12,INK);
        DrawBatcher.flushPending();
        if(confirm!=null){
            center(question,243,143,13,PAPER);
            button("Отмена",147,166,90,27,false,()->confirm=null);
            button("Да",249,166,90,27,true,()->{Runnable action=confirm;confirm=null;action.run();});
        }else{
            center("Превращение пешки",243,138,12,PAPER);
            for(int i=0;i<4;i++){
                char p="qrbn".charAt(i);
                int x=147+49*i;
                button("",x,154,44,43,false,()->move(promote,""+p));
                piece(game.white?Character.toUpperCase(p):p,x+3,156,38);
            }
        }
    }
}
