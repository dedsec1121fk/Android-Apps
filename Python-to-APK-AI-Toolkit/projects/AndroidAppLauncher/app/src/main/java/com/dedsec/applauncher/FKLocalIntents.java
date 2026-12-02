package com.dedsec.applauncher;

import java.text.Normalizer;
import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Privacy-first local natural-language router for FK.
 * Pure Java: independent of Android permissions and cloud accounts.
 * Only returns whitelisted, user-visible actions.
 */
final class FKLocalIntents {
    static final class Match {
        final String action;
        final String value;
        Match(String action,String value){this.action=action;this.value=value;}
    }
    private static final Pattern NUMBER=Pattern.compile("(?<!\\d)(\\d{1,4})(?!\\d)");
    private static final Pattern CLOCK=Pattern.compile("(?<!\\d)([01]?\\d|2[0-3])[:.]([0-5]\\d)(?!\\d)");
    private FKLocalIntents(){}

    static String normalize(String input){
        if(input==null)return "";
        String folded=Normalizer.normalize(input.toLowerCase(Locale.ROOT),
            Normalizer.Form.NFD).replaceAll("\\p{M}+","");
        return folded.trim().replaceAll("\\s+"," ");
    }

    private static boolean has(String text,String... choices){
        for(String item:choices)if(text.contains(item))return true;
        return false;
    }

    private static String stripPrefix(String original,String normalized,String... prefixes){
        for(String prefix:prefixes){
            if(normalized.startsWith(prefix)){
                // Normalization can remove accents, not characters, so indices
                // generally align except decomposed original strings. Avoid
                // slicing the original by normalized character offsets.
                return normalized.substring(prefix.length()).trim();
            }
        }
        return null;
    }

    static boolean isWakePhrase(String raw){
        String v=normalize(raw).replaceAll("[\\p{P}\\p{S}]+"," ").trim().replaceAll("\\s+"," ");
        return v.matches("(hi|hey|hello|γεια|γεια σου) (fk|f k|ef kay|εφ κει|εφ κεϊ|εφ κειι)");
    }

    // Preserve the original command (case, Greek accents, punctuation).
    private static final Pattern WAKE_PREFIX=Pattern.compile(
        "^(?:hi|hey|hello|γεια(?:\\s+σου)?)[, ]+\\s*(?:f[.]?\\s*k[.]?|eff?\\s+kay|εφ\\s+κ[εέ][ιίϊΐ])(?=$|[\\s\\p{P}])",
        Pattern.CASE_INSENSITIVE|Pattern.UNICODE_CASE);
    static String wakeCommand(String raw){
        if(raw==null)return null;
        String trimmed=raw.trim();
        Matcher match=WAKE_PREFIX.matcher(trimmed);
        if(!match.find())return isWakePhrase(trimmed)?"":null;
        return trimmed.substring(match.end()).replaceFirst("^[\\s,.:;!?–—-]+","").trim();
    }

    static Match parse(String raw){
        String v=normalize(raw);
        if(isWakePhrase(v))return new Match("hello","");
        if(v.startsWith("hey fk ")||v.startsWith("ok fk ")||v.startsWith("hi fk ")||v.startsWith("γεια fk ")){
            v=v.substring(v.indexOf(' ',v.indexOf(' ')+1)+1).trim();
        }else if(v.startsWith("fk ")){
            v=v.substring(3).trim();
        }
        if(v.isEmpty())return null;
        if(v.matches("(stop speaking|stop talking|silence|σταματα να μιλας|σταματα την εκφωνηση)[.!]?"))
            return new Match("stop_speaking","");
        if(v.matches("(open |show |ανοιξε |δειξε )?(bluetooth settings|ρυθμισεις bluetooth)[.!?]?"))return new Match("bluetooth","");
        if(v.matches("(open |show |ανοιξε |δειξε )?(display settings|ρυθμισεις οθονης)[.!?]?"))return new Match("display","");
        if(v.matches("(what apps did i (open|use) recently|which apps did i open last|ποιες εφαρμογες ανοιξα προσφατα)[?!.;]?"))return new Match("recent_apps","");
        if(v.matches("(is (my )?bluetooth (on|enabled)|ειναι (το )?bluetooth ενεργο)[?!.;]?"))return new Match("bluetooth_status","");
        if(v.matches("(is (my )?location (on|enabled)|ειναι (η )?τοποθεσια ενεργη)[?!.;]?"))return new Match("location_status","");
        if(v.matches("(charging status|am i charging|is my phone charging|φορτιζει το κινητο|κατασταση φορτισης)[?!.]?"))
            return new Match("charging","");
        if(v.matches("(show |list |δειξε )?(recent apps|recent applications|προσφατες εφαρμογες)[.!]?"))
            return new Match("recent_apps","");
        if(v.matches("(convert|μετατρεψε) .+"))return new Match("convert",
            v.replaceFirst("^(convert|μετατρεψε) +",""));
        if(v.matches("(copy text|αντιγραψε κειμενο) .+")){
            String literal=raw.trim().replaceFirst("(?iu)^(copy\\s+text|αντίγραψε\\s+κείμενο|αντιγραψε\\s+κειμενο)\\s+","");
            return new Match("copy_text",literal.equals(raw.trim())?"":literal);
        }
        if(v.matches("(show |open |δειξε |ανοιξε )?(mobile data settings|network settings|ρυθμισεις δεδομενων|ρυθμισεις δικτυου)[.!]?"))
            return new Match("network_settings","");
        if(v.matches("(show |open |δειξε |ανοιξε )?(app info|πληροφοριες εφαρμογης) .+"))
            return new Match("app_info",v.replaceFirst("^(show |open |δειξε |ανοιξε )?(app info|πληροφοριες εφαρμογης) +",""));

        if(v.matches("(please |παρακαλω )?(calculate|compute|υπολογισε) .+"))return new Match("calculate",v.replaceFirst("^(please |παρακαλω )?(calculate|compute|υπολογισε) +",""));
        if(v.matches("(how much is|what is|ποσο κανει|ποσο ειναι) [0-9 .+*/()%−×÷-]+\\??"))return new Match("calculate",v.replaceFirst("^(how much is|what is|ποσο κανει|ποσο ειναι) +","").replace("?",""));
        if(v.matches("(open |show |ανοιξε |δειξε )?(location settings|gps settings|ρυθμισεις τοποθεσιας)"))return new Match("location_settings","");
        if(v.matches("(open |show |ανοιξε |δειξε )?(notification settings|ρυθμισεις ειδοποιησεων)"))return new Match("notification_settings","");
        if(v.matches("(open |show |ανοιξε |δειξε )?(accessibility settings|ρυθμισεις προσβασιμοτητας)"))return new Match("accessibility_settings","");
        if(v.matches("(open |show |ανοιξε |δειξε )?(battery settings|ρυθμισεις μπαταριας)"))return new Match("battery_settings","");
        if(v.matches("(open |show |ανοιξε |δειξε )?(privacy settings|ρυθμισεις απορρητου)"))return new Match("privacy_settings","");
        if(v.matches("(open |show |ανοιξε |δειξε )?(downloads|download folder|ληψεις)"))return new Match("downloads","");
        if(v.matches("(open |show |ανοιξε |δειξε )?(ghost mode|ghost-mode|app monitor|offline survival|offline website|phone specs)"))return new Match("open_app",v.replaceFirst("^(open |show |ανοιξε |δειξε )",""));
        if(v.matches("(are you offline|do you need internet|χρειαζεσαι ιντερνετ|λειτουργεις εκτος συνδεσης)\\??"))return new Match("offline_help","");
        if(v.matches("(search|look up|google|ψαξε|αναζητησε) .+"))return new Match("search",v.replaceFirst("^(search|look up|google|ψαξε|αναζητησε) +",""));
        if(v.matches("(navigate|directions|take me to|οδηγιες για|πηγαινε με|πλοηγηση) .+"))return new Match("navigate",v.replaceFirst("^(navigate|directions|take me to|οδηγιες για|πηγαινε με|πλοηγηση) +",""));
        if(v.matches("(open |launch |start |ανοιξε |ξεκινα )?(linux vm|linux virtual machine|virtual linux|εικονικη μηχανη linux)"))return new Match("linux_vm","");
        if(v.matches("(open |launch |start |ανοιξε |ξεκινα )?(dedsec os|dedsec desktop|desktop mode|γραφικο περιβαλλον)"))return new Match("desktop","");
        if(v.matches("(open |launch |start |ανοιξε |ξεκινα )?(linux environment|linux mode|termux setup|linux setup|περιβαλλον linux)"))return new Match("linux","");
        if(v.matches("(explain|describe|why|how do i|how does|what is|what are|εξηγησε|γιατι|πως λειτουργει) .+"))return null;
        if(has(v,"who are you","τι εισαι","ποιος εισαι","τι μπορεις να κανεις",
            "what can you do","βοηθεια","help me","commands")){
            return new Match("help","");
        }
        if(v.equals("hi")||v.equals("hello")||v.equals("γεια")||
            v.equals("γεια σου")||v.equals("καλημερα")||v.equals("καλησπερα"))
            return new Match("hello","");
        if(v.equals("thank you")||v.equals("thanks")||v.equals("ευχαριστω"))
            return new Match("thanks","");
        if(v.equals("time")||v.equals("ωρα")||
            has(v,"what time","tell me the time","τι ωρα","ποση ωρα ειναι"))
            return new Match("time","");
        if(v.equals("date")||v.equals("today")||v.equals("ημερομηνια")||
            has(v,"what date","what day","τι ημερομηνια","τι μερα","σημερα ειναι"))
            return new Match("date","");
        if(v.matches("(open |launch |show |ανοιξε )?(launcher settings|home settings|ρυθμισεις launcher)"))return new Match("launcher_settings","");
        if(v.matches("(open |launch |start |ανοιξε )?(terminal|local terminal|shell|τερματικο)"))return new Match("terminal","");
        if(v.matches("(list |show |what are |ποιες ειναι )?(my |installed |all |οι )?(apps|applications|εφαρμογες)"))return new Match("app_inventory","");
        if(has(v,"phone model","device model","android version","μοντελο κινητου","εκδοση android"))return new Match("phone_model","");
        if(v.matches("(open |show |ανοιξε )?(display settings|screen settings|ρυθμισεις οθονης)"))return new Match("display","");
        if(v.matches("(open |show |ανοιξε )?(app permissions|permission settings|δικαιωματα εφαρμογης)"))return new Match("permissions","");
        if(has(v,"storage","free space","ram","memory usage","cpu","processor","device specs","phone specs","αποθηκευτικ","μνημη","επεξεργαστ","προδιαγραφ","wifi signal","wi-fi signal","σημα wifi"))return new Match("device_metrics","");
        if(has(v,"battery","μπαταρια","μπαταριας","ποσο φορτι","ποση φορτιση"))
            return new Match("battery","");
        if(has(v,"μεταφορα","μεταφερε","transfer my","transfer phone",
            "transfer files","dedsec transfer","phone transfer"))
            return new Match("transfer","");
        if(has(v,"wifi","wi-fi","γουαι φαι","ασυρματο δικτυο"))
            return new Match("wifi","");
        if(has(v,"bluetooth","μπλουτουθ"))
            return new Match("bluetooth","");
        if(has(v,"airplane mode","flight mode","λειτουργια πτησης"))
            return new Match("airplane","");
        if(has(v,"sound settings","volume settings","ρυθμισεις ηχου"))
            return new Match("sound","");
        if(v.equals("settings")||v.equals("ρυθμισεις")||
            has(v,"open settings","ανοιξε ρυθμισεις","πηγαινε στις ρυθμισεις"))
            return new Match("settings","");
        if(has(v,"camera","καμερα","φωτογραφικη μηχανη"))
            return new Match("camera","");

        String dial=stripPrefix(v,v,"call ","dial ","καλεσε ","τηλεφωνησε ");
        if(dial!=null) {
            String digits=dial.replaceAll("[^0-9+]","");
            if(digits.matches("\\+?[0-9]{3,15}"))return new Match("dial",digits);
            return new Match("dial_invalid","");
        }

        boolean timer=has(v,"timer","countdown","χρονομετρο","αντιστροφη μετρηση");
        if(timer){
            if(v.matches("(?U).*(seconds?|secs?|δευτερολεπτ[οα])\\b.*")){
                boolean mixedUnits=v.matches("(?U).*\\b(minutes?|λεπτ[οα]|hours?|ωρ[αε]ς?)\\b.*");
                boolean negative=v.matches(".*-\\s*\\d.*");
                int seconds=mixedUnits||negative?-1:numberMinutes(v);
                return seconds>=1&&seconds<=86400?new Match("timer_seconds",String.valueOf(seconds))
                    :new Match("timer_invalid","");
            }
            int minutes=numberMinutes(v);
            return minutes>=1&&minutes<=1440?
                new Match("timer",String.valueOf(minutes)):new Match("timer_invalid","");
        }

        boolean alarm=has(v,"alarm","ξυπνητηρι","ξυπνα με");
        if(alarm){
            Matcher time=CLOCK.matcher(v);
            if(time.find())return new Match("alarm",
                String.format(Locale.ROOT,"%02d:%02d",
                    Integer.parseInt(time.group(1)),Integer.parseInt(time.group(2))));
            Matcher hour=NUMBER.matcher(v);
            if(hour.find()){
                int h=Integer.parseInt(hour.group(1));
                if(h>=0&&h<24)
                    return new Match("alarm",String.format(Locale.ROOT,"%02d:00",h));
            }
            return new Match("alarm_invalid","");
        }

        String app=stripPrefix(v,v,"open ","launch ","start ","run ",
            "ανοιξε ","ανοιξε την εφαρμογη ","ξεκινα ","τρεξε ");
        if(app!=null){
            app=app.replaceFirst("^(the app |app |την εφαρμογη |την |τη |το |τον )","");
            if(!app.isEmpty())return new Match("open_app",app);
        }

        String search=stripPrefix(v,v,"search ","look up ","google ",
            "ψαξε ","αναζητησε ","ψαξε στο ιντερνετ ","βρες πληροφοριες για ");
        if(search!=null && !search.isEmpty())return new Match("search",search);

        String navigate=stripPrefix(v,v,"navigate ","directions ","take me to ",
            "οδηγιες για ","πηγαινε με ","πλοηγηση ","πως θα παω ");
        if(navigate!=null && !navigate.isEmpty())return new Match("navigate",navigate);
        return null;
    }

    private static int numberMinutes(String v){
        Matcher numeric=NUMBER.matcher(v);
        if(numeric.find()){
            int count;
            try{count=Integer.parseInt(numeric.group(1));}
            catch(NumberFormatException error){return -1;}
            if(has(v,"hour","hours","ωρα","ωρες") &&
               !has(v,"minute","minutes","λεπτο","λεπτα"))return count*60;
            return count;
        }
        String[] words={"one","two","three","four","five","six",
            "seven","eight","nine","ten","fifteen","twenty","thirty",
            "ενα","δυο","τρια","τεσσερα","πεντε","εξι","επτα","οκτω",
            "εννεα","δεκα","δεκαπεντε","εικοσι","τριαντα"};
        int[] values={1,2,3,4,5,6,7,8,9,10,15,20,30,1,2,3,4,5,6,7,8,9,10,15,20,30};
        for(int i=0;i<words.length;i++){
            if(Pattern.compile("(^|\\s)"+Pattern.quote(words[i])+"(\\s|$)").matcher(v).find())
                return has(v,"hour","hours","ωρα","ωρες")?values[i]*60:values[i];
        }
        return -1;
    }
}
