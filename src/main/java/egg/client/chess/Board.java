package egg.client.chess;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;

// a1 is square 0. Uppercase pieces are white. Moves use coordinate notation.
final class Board {
    char[] cells=("RNBQKBNRPPPPPPPP"+".".repeat(32)+"pppppppprnbqkbnr").toCharArray();
    int rights=15, ep=-1, quiet, ply;
    boolean white=true;
    final List<String> moves=new ArrayList<>();
    private final HashMap<String,Integer> repeats=new HashMap<>();
    String result="";
    Board(){repeats.put(key(),1);}
    static String square(int n){return ""+(char)('a'+n%8)+(char)('1'+n/8);}
    static int index(String m,int i){return m.charAt(i)-'a'+8*(m.charAt(i+1)-'1');}
    int king(boolean side){for(int i=0;i<64;i++) if(cells[i]==(side?'K':'k'))return i;return -1;}
    boolean check(){return attacked(king(white),!white);}
    private boolean clear(int a,int b) {
        int step=Integer.compare(b%8,a%8)+8*Integer.compare(b/8,a/8);
        for(int i=a+step;i!=b;i+=step)if(cells[i]!='.')return false;
        return true;
    }
    private boolean attacks(int a,int b) {
        int x=Math.abs(a%8-b%8), y=Math.abs(a/8-b/8);
        if(a==b)return false;
        return switch(Character.toUpperCase(cells[a])){
            case 'P' -> x==1 && b/8-a/8==(cells[a]=='P'?1:-1);
            case 'N' -> x*y==2;
            case 'K' -> Math.max(x,y)==1;
            case 'B' -> x==y && clear(a,b);
            case 'R' -> x*y==0 && clear(a,b);
            case 'Q' -> (x==y || x*y==0) && clear(a,b);
            default -> false;
        };
    }
    private boolean attacked(int b,boolean by){
        for(int i=0;i<64;i++)if(cells[i]!='.' && Character.isUpperCase(cells[i])==by && attacks(i,b))return true;
        return false;
    }
    boolean legal(int a,int b) {
        if(a<0 || b<0 || a>=64 || b>=64 || a==b || cells[a]=='.' || Character.isUpperCase(cells[a])!=white)return false;
        char target=cells[b], piece=Character.toUpperCase(cells[a]);
        if(target!='.' && (Character.isUpperCase(target)==white || Character.toUpperCase(target)=='K'))return false;
        int dir=white?8:-8;
        if(piece=='P'){
            if(a%8==b%8){
                if(target!='.' || (b-a!=dir && !(a/8==(white?1:6) && b-a==2*dir && cells[a+dir]=='.')))return false;
            }else if(!attacks(a,b) || (target=='.' && b!=ep))return false;
        }else if(piece=='K' && a==(white?4:60) && Math.abs(a-b)==2){
            int d=b>a?1:-1, rook=a+(d>0?3:-4);
            int flag=(white?1:4)*(d>0?1:2);
            if((rights&flag)==0 || cells[rook]!=(white?'R':'r') || !clear(a,rook) || check() || attacked(a+d,!white))return false;
        }else if(!attacks(a,b))return false;
        char[] original=cells;
        cells=cells.clone();
        place(a,b,'q');
        boolean safe=!check();
        cells=original;
        return safe;
    }
    private void place(int a,int b,char promo) {
        char piece=cells[a];
        cells[a]='.';
        if(Character.toUpperCase(piece)=='P'){
            if(b==ep)cells[b+(white?-8:8)]='.';
            if(b/8==0 || b/8==7)piece=white?Character.toUpperCase(promo):promo;
        }else if(Character.toUpperCase(piece)=='K' && Math.abs(b-a)==2){
            int rook=a+(b>a?3:-4);
            cells[(a+b)/2]=cells[rook];cells[rook]='.';
        }
        cells[b]=piece;
    }
    boolean promotes(int a,int b){return Character.toUpperCase(cells[a])=='P' && (b/8==0 || b/8==7);}
    private int rookMask(int square){return switch(square){case 0->2;case 7->1;case 56->8;case 63->4;default->0;};}
    boolean play(String m) {
        if(!result.isEmpty() || !m.matches("[a-h][1-8][a-h][1-8][qrbn]?"))return false;
        int a=index(m,0),b=index(m,2);
        if(!legal(a,b) || promotes(a,b)!=(m.length()==5))return false;
        char type=Character.toUpperCase(cells[a]);
        quiet=type=='P'||cells[b]!='.'?0:quiet+1;
        if(type=='K')rights&=white?12:3;
        rights&=~(rookMask(a)|rookMask(b));
        place(a,b,m.length()==5?m.charAt(4):'q');
        ep=type=='P' && Math.abs(b-a)==16?(a+b)/2:-1;
        white=!white;ply++;moves.add(m);
        int occurrences=repeats.merge(key(),1,Integer::sum);
        if(!hasMove())result=check()?(white?"Мат · победа чёрных":"Мат · победа белых"):"Пат · ничья";
        else if(insufficient())result="Ничья · мало фигур";
        else if(quiet>=100)result="Ничья · 50 ходов";
        else if(occurrences>=3)result="Ничья · повтор";
        return true;
    }
    private boolean hasMove(){
        for(int a=0;a<64;a++)for(int b=0;b<64;b++)if(legal(a,b))return true;
        return false;
    }
    private String key(){
        int effective=-1;
        if(ep>=0)for(int i=0;i<64;i++)if(Character.toUpperCase(cells[i])=='P' && legal(i,ep)){effective=ep;break;}
        return new String(cells)+white+"/"+rights+"/"+effective;
    }
    private boolean insufficient(){
        int knights=0,bishops=0,colors=0;
        for(int i=0;i<64;i++)switch(Character.toUpperCase(cells[i])){
            case 'K','.':break;
            case 'N':knights++;break;
            case 'B':bishops++;colors|=1<<((i%8+i/8)%2);break;
            default:return false;
        }
        return knights+bishops<=1 || knights==0 && colors!=3;
    }
}
