package egg.client.chess;

import java.util.Arrays;

public class ChessCheck {
    static void check(boolean ok){if(!ok)throw new AssertionError();}
    static Board game(String moves){
        Board b=new Board();
        for(String m:moves.split(" "))check(b.play(m));
        return b;
    }
    static int perft(Board b,int depth){
        int count=0;
        for(int i=0;i<64;i++)for(int j=0;j<64;j++)if(b.legal(i,j)){
            for(String suffix:b.promotes(i,j)?new String[]{"q","r","b","n"}:new String[]{""}){
                if(depth==1){count++;continue;}
                Board copy=new Board();
                copy.cells=b.cells.clone();copy.rights=b.rights;copy.ep=b.ep;copy.white=b.white;
                check(copy.play(Board.square(i)+Board.square(j)+suffix));
                count+=perft(copy,depth-1);
            }
        }
        return count;
    }
    public static void main(String[] args) {
        int count=perft(new Board(),4);
        System.out.println("Perft(4): "+count);check(count==197281);
        Board b=game("f2f3 e7e5 g2g4 d8h4");
        check(b.check()&&!b.result.isEmpty()&&!b.play("a2a3"));
        b=game("e2e4 a7a6 e4e5 d7d5 e5d6");check(b.cells[35]=='.');
        b=game("e2e4 e7e5 g1f3 b8c6 f1c4 g8f6 e1g1");check(b.cells[5]=='R'&&b.cells[6]=='K');
        b=game("g1f3 g8f6 f3g1 f6g8 g1f3 g8f6 f3g1 f6g8");check(!b.result.isEmpty());
        b=new Board();Arrays.fill(b.cells,'.');b.cells[0]='K';b.cells[63]='k';b.cells[48]='P';
        check(!b.play("a7a8")&&b.play("a7a8n")&&b.cells[56]=='N');
        b=new Board();Arrays.fill(b.cells,'.');b.cells[0]='K';b.cells[63]='k';b.cells[9]='q';
        check(b.play("a1b1")==false);
        b=new Board();Arrays.fill(b.cells,'.');b.cells[0]='K';b.cells[63]='k';b.cells[50]='Q';b.cells[45]='K';b.cells[0]='.';
        check(b.play("c7f7")&&!b.check()&&!b.result.isEmpty());
        System.out.println("Rules OK");
        String code=Room.createCode();
        Room a=new Room(code,true),z=new Room(code,false);
        Board x=new Board(),y=new Board();
        a.connected(true);z.connected(true);
        long now=10000;
        for(int i=0;i<4;i++){
            a.tick(x);z.tick(y);
            a.receive(z.poll(now));z.receive(a.poll(now));now+=2000;
        }
        check(a.ready()&&z.ready());
        check(x.play("e2e4"));a.tick(x);
        String lost=a.poll(now);
        z.receive(lost.substring(0,20)+"!!!"+lost.substring(23));z.tick(y);check(y.ply==0);
        z.receive(a.poll(now+2000));z.receive(lost);z.tick(y);check(y.ply==1);
        check(y.play("e7e5"));z.tick(y);a.receive(z.poll(now+4000));a.tick(x);
        check(x.ply==2 && Arrays.equals(x.cells,y.cells));
        z.resigned=true;z.tick(y);a.receive(z.poll(now+6000));a.tick(x);check(!x.result.isEmpty());
        System.out.println("Encrypted room handshake, moves, corruption, retry, replay and resignation OK");
    }
}
