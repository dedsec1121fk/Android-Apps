package com.dedsec.applauncher;

import java.text.DecimalFormat;
import java.text.DecimalFormatSymbols;
import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * On-device micro-results. Never interprets code or reaches the network.
 * Supports simple arithmetic and a selected set of commonly used conversions.
 */
final class LauncherSearchTools {
    private static final String NUMBER="(-?\\d{1,12}(?:\\.\\d{1,9})?)";
    private static final Pattern MATH=Pattern.compile(
        "^\\s*"+NUMBER+"\\s*([+*/\\-])\\s*"+NUMBER+"\\s*=*\\s*$");
    private static final Pattern UNIT=Pattern.compile(
        "^\\s*"+NUMBER+"\\s*(km|mi|mile|miles|kg|lb|lbs|cm|in|inch|inches|m|ft|feet|l|liter|litre|gal|c|f)"+
        "\\s*(?:to|in|->|→)\\s*(km|mi|mile|miles|kg|lb|lbs|cm|in|inch|inches|m|ft|feet|l|liter|litre|gal|c|f)\\s*$",
        Pattern.CASE_INSENSITIVE);

    private LauncherSearchTools(){}
    private static String format(double x){
        DecimalFormat fmt=new DecimalFormat("0.######",
            DecimalFormatSymbols.getInstance(Locale.ROOT));
        return fmt.format(x);
    }
    private static String normalize(String u){
        switch(u.toLowerCase(Locale.ROOT)){
            case "mile":case "miles":return "mi";
            case "lbs":return "lb";
            case "inch":case "inches":return "in";
            case "feet":return "ft";
            case "liter":case "litre":return "l";
            default:return u.toLowerCase(Locale.ROOT);
        }
    }
    static String result(String query){
        if(query==null || query.length()>100)return null;
        try{
            Matcher math=MATH.matcher(query);
            if(math.matches()){
                double a=Double.parseDouble(math.group(1));
                double b=Double.parseDouble(math.group(3));
                double output;
                switch(math.group(2)){
                    case "+":output=a+b;break;
                    case "-":output=a-b;break;
                    case "*":output=a*b;break;
                    case "/":if(b==0)return null;output=a/b;break;
                    default:return null;
                }
                return Double.isFinite(output)?format(a)+" "+math.group(2)+
                    " "+format(b)+" = "+format(output):null;
            }
            Matcher unit=UNIT.matcher(query);
            if(unit.matches()){
                double amount=Double.parseDouble(unit.group(1));
                String from=normalize(unit.group(2)),to=normalize(unit.group(3));
                double answer;
                if(from.equals(to))answer=amount;
                else if(from.equals("km")&&to.equals("mi"))answer=amount*0.6213711922;
                else if(from.equals("mi")&&to.equals("km"))answer=amount/0.6213711922;
                else if(from.equals("kg")&&to.equals("lb"))answer=amount*2.2046226218;
                else if(from.equals("lb")&&to.equals("kg"))answer=amount/2.2046226218;
                else if(from.equals("cm")&&to.equals("in"))answer=amount/2.54;
                else if(from.equals("in")&&to.equals("cm"))answer=amount*2.54;
                else if(from.equals("m")&&to.equals("ft"))answer=amount*3.280839895;
                else if(from.equals("ft")&&to.equals("m"))answer=amount/3.280839895;
                else if(from.equals("l")&&to.equals("gal"))answer=amount*0.2641720524;
                else if(from.equals("gal")&&to.equals("l"))answer=amount/0.2641720524;
                else if(from.equals("c")&&to.equals("f"))answer=amount*9/5+32;
                else if(from.equals("f")&&to.equals("c"))answer=(amount-32)*5/9;
                else return null;
                if(!Double.isFinite(answer))return null;
                return format(amount)+" "+from+" = "+format(answer)+" "+to;
            }
        }catch(NumberFormatException ignored){}
        return null;
    }
}
