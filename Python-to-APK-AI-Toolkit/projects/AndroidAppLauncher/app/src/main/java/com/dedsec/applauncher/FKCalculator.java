package com.dedsec.applauncher;
import java.math.BigDecimal;
import java.math.MathContext;
final class FKCalculator {
    private final String text;
    private int pos,depth;
    private static final MathContext MC=MathContext.DECIMAL64;
    private FKCalculator(String raw){
        text=raw.replace("×","*").replace("÷","/").replace("−","-").replaceAll("\\s+","");
        if(text.isEmpty()||text.length()>160||!text.matches("[0-9.+*/()%\\-]+"))throw new IllegalArgumentException();
    }
    static String evaluate(String raw){
        FKCalculator p=new FKCalculator(raw);
        BigDecimal value=p.expression();
        if(p.pos!=p.text.length())throw new IllegalArgumentException();
        return value.stripTrailingZeros().toPlainString();
    }
    private boolean take(char c){if(pos<text.length()&&text.charAt(pos)==c){pos++;return true;}return false;}
    private BigDecimal expression(){
        BigDecimal n=term();
        while(true){if(take('+'))n=n.add(term(),MC);else if(take('-'))n=n.subtract(term(),MC);else return n;}
    }
    private BigDecimal term(){
        BigDecimal n=factor();
        while(true){if(take('*'))n=n.multiply(factor(),MC);else if(take('/'))n=n.divide(factor(),MC);else return n;}
    }
    private BigDecimal factor(){
        if(++depth>24)throw new IllegalArgumentException();
        try{
            BigDecimal n;
            if(take('+'))n=factor();else if(take('-'))n=factor().negate(MC);
            else if(take('(')){n=expression();if(!take(')'))throw new IllegalArgumentException();}
            else{int start=pos;while(pos<text.length()&&(Character.isDigit(text.charAt(pos))||text.charAt(pos)=='.'))pos++;
                if(start==pos)throw new IllegalArgumentException();n=new BigDecimal(text.substring(start,pos),MC);}
            if(take('%'))n=n.movePointLeft(2);
            return n;
        }finally{depth--;}
    }
}
