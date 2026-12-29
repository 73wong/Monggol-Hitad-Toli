package org.example.mongoldictionary;
import org.json.JSONObject;
import java.text.Normalizer;
import java.util.Locale;
import java.util.regex.Pattern;
/** Optional transliteration equivalences; FVS/joiners fold for search while NNBSP/MVS stay distinct. */
public final class SearchRules {
    public static final String[] FIELDS={"mongolian","transliteration","pronunciation_extra","definition"};
    private static final Pattern HOMOGRAPH_SUFFIX_PATTERN = Pattern.compile("\\s*/\\d+$");
    private static final Pattern NEWLINE_PATTERN = Pattern.compile("\\n");
    private static final Pattern SLASH_SEP_PATTERN = Pattern.compile(" / ", Pattern.LITERAL);
    private static final Pattern SENSE_SPLIT_PATTERN = Pattern.compile("[①-⑳㉑-㉟㊱-㊿]|〔[^〕]+〕");
    private static final Pattern TAG_PAREN_PATTERN = Pattern.compile("〈[^〉]+〉|\\([^)]*\\)");
    private static final Pattern GLOSS_SPLIT_PATTERN = Pattern.compile("[：。；（]");

    static final class PreparedQuery {
        final String rawTrimmed;
        final String q;
        final String cyrQ;
        final String tq;
        final int scope;
        final int mode;
        final boolean ignoreCase;
        final boolean fuzzy;
        final boolean foldCyrillic;
        final boolean hasMongol;
        final boolean hasAsciiTranslit;

        PreparedQuery(String query, int scope, int mode, boolean ignoreCase, boolean fuzzy, boolean foldCyrillic) {
            this.rawTrimmed = prepare(query, false);
            this.q = ignoreCase ? prepare(query, true) : this.rawTrimmed;
            this.cyrQ = (foldCyrillic && !ignoreCase) ? prepare(query, true) : this.q;
            this.tq = prepare(TransliterationDisplay.toSearchAscii(query), ignoreCase);
            this.scope = scope;
            this.mode = mode;
            this.ignoreCase = ignoreCase;
            this.fuzzy = fuzzy;
            this.foldCyrillic = foldCyrillic;
            this.hasMongol = hasMongolScript(this.rawTrimmed);
            this.hasAsciiTranslit = hasAsciiLetter(this.tq);
        }
    }

    private static boolean isMongolSearchControl(char c){
        return (c>='\u180b'&&c<='\u180d')||c=='\u180f'||c=='\u200c'||c=='\u200d';
    }
    public static String prepare(String s,boolean ignoreCase){
        int len=s.length();
        boolean ascii=true;
        StringBuilder b=new StringBuilder(len);
        for(int i=0;i<len;i++){
            char c=s.charAt(i);
            if(c>=128){
                if(isMongolSearchControl(c))continue;
                if((c>='\u2010'&&c<='\u2015')||c=='\u2212'||c=='\uFF0D'){b.append('-');continue;}
                ascii=false;
            }
            b.append(c);
        }
        String trimmed=b.toString().trim();
        String n=ascii?trimmed:Normalizer.normalize(trimmed,Normalizer.Form.NFC);
        return ignoreCase?n.toLowerCase(Locale.ROOT):n;
    }
    private static String stripDisplayMarkers(String s){
        StringBuilder b=new StringBuilder(s.length());
        for(int i=0;i<s.length();i++){
            char c=s.charAt(i);
            if(c=='\''||c=='`'||c=='*')continue;
            if(c=='D')b.append('d');
            else if(c=='T')b.append('t');
            else if(c=='K')b.append('k');
            else if(c=='C')b.append('c');
            else b.append(c);
        }
        return b.toString();
    }
    private static void addTranslitForms(java.util.LinkedHashSet<String> forms,String item){
        forms.add(item);
        String clean=stripDisplayMarkers(item);
        if(!clean.isEmpty()&&!clean.equals(item))forms.add(clean);
        if(item.indexOf('_')>=0)forms.add(item.replace("_",""));
        if(clean.indexOf('_')>=0&&!clean.equals(item))forms.add(clean.replace("_",""));
    }
    // Spaced slashes denote alternatives; homograph sense suffixes (/1, /2) remain exact-searchable by bare form too.
    public static String[] variants(String value,int field){
        if(field==0&&value.contains(" / ")){
            java.util.LinkedHashSet<String> forms=new java.util.LinkedHashSet<>();
            forms.add(value);
            for(String p:SLASH_SEP_PATTERN.split(value)){String t=p.trim();if(!t.isEmpty())forms.add(t);}
            return forms.toArray(new String[0]);
        }
        if(field==2){
            java.util.LinkedHashSet<String> forms=new java.util.LinkedHashSet<>();
            String[] lines=value.indexOf('\n')>=0?NEWLINE_PATTERN.split(value):new String[]{value};
            for(String line:lines){
                forms.add(line);
                String trimmed=line.trim();
                int open=trimmed.indexOf('(');
                int close=open>0?trimmed.indexOf(')',open+1):-1;
                if(open>0&&close==trimmed.length()-1&&trimmed.indexOf('(',open+1)<0){
                    String before=trimmed.substring(0,open);
                    boolean spaced=Character.isWhitespace(before.charAt(before.length()-1));
                    String stem=before.trim();
                    String inner=trimmed.substring(open+1,close).trim();
                    if(!stem.isEmpty())forms.add(stem);
                    if(!inner.isEmpty())forms.add((spaced||inner.length()>=3)?inner:(stem+inner));
                }
            }
            return forms.toArray(new String[0]);
        }
        if(field==1){
            java.util.LinkedHashSet<String> forms=new java.util.LinkedHashSet<>();
            String[] rawParts=value.contains(" / ")?SLASH_SEP_PATTERN.split(value):new String[]{value};
            for(String rawForm:rawParts){
                String[] tildeParts=rawForm.indexOf('～')>=0?rawForm.split("～"):new String[0];
                java.util.ArrayList<String> parts=new java.util.ArrayList<>();
                parts.add(rawForm);
                for(String tp:tildeParts)if(!tp.isEmpty())parts.add(tp);
                for(String form:parts){
                    String base=form.indexOf('/')>=0?HOMOGRAPH_SUFFIX_PATTERN.matcher(form).replaceFirst(""):form;
                    String[] rawForms=base.equals(form)?new String[]{form}:new String[]{form,base};
                    for(String candidate:rawForms){
                        String[] expanded=(candidate.startsWith("-")&&candidate.length()>1)?new String[]{candidate,candidate.substring(1)}:new String[]{candidate};
                        for(String item:expanded){
                            addTranslitForms(forms,item);
                            if(item.endsWith("(n)")&&item.length()>3){
                                String stem=item.substring(0,item.length()-3);
                                addTranslitForms(forms,stem);
                                addTranslitForms(forms,stem+"n");
                            }
                        }
                    }
                }
            }
            return forms.toArray(new String[0]);
        }
        return new String[]{value};
    }
    static boolean hasMongolScript(String s){
        for(int i=0;i<s.length();i++){char c=s.charAt(i);if(c>='\u1800'&&c<='\u18af')return true;}
        return false;
    }
    private static String mongolCharLatin(char c,boolean front){
        switch(c){
            case '\u1820':return "a"; case '\u1821':return "e"; case '\u1822':return "i";
            case '\u1823':return "o"; case '\u1824':return "u"; case '\u1825':return "O"; case '\u1826':return "U"; case '\u1827':return "E";
            case '\u1828':return "n"; case '\u1829':return "ng"; case '\u182a':return "b"; case '\u182b':return "p";
            case '\u182c':return front?"k":"q"; case '\u182d':return front?"g":"G";
            case '\u182e':return "m"; case '\u182f':return "l"; case '\u1830':return "s"; case '\u1831':return "S";
            case '\u1832':return "t"; case '\u1833':return "d"; case '\u1834':return "c"; case '\u1835':return "j";
            case '\u1836':return "y"; case '\u1837':return "r"; case '\u1838':return "w";
            case '\u1839':return "f"; case '\u183a':return "K"; case '\u183b':return "C"; case '\u183c':return "c"; case '\u183d':return "z";
            case '\u183e':return "H"; case '\u183f':return "R"; case '\u1840':return "lh"; case '\u1841':return "zh"; case '\u1842':return "ch";
            default:return "";
        }
    }
    private static boolean isMascVowel(char c) {
        return c == '\u1820' || c == '\u1823' || c == '\u1824';
    }
    private static boolean isFemVowel(char c) {
        return c == '\u1821' || c == '\u1825' || c == '\u1826' || c == '\u1827';
    }
    private static boolean isMongolFormatChar(char c) {
        return (c >= '\u180b' && c <= '\u180f') || c == '\u200c' || c == '\u200d';
    }
    private static boolean isFrontVelar(String word, int start, int end, int pos, boolean hasMasc, boolean hasFem) {
        for (int i = pos + 1; i < end; i++) {
            char next = word.charAt(i);
            if (isMongolFormatChar(next)) continue;
            if (isMascVowel(next)) return false;
            if (isFemVowel(next) || next == '\u1822') return true;
            break;
        }
        if (!hasMasc) return true;
        if (!hasFem) return false;
        for (int i = pos - 1; i >= start; i--) {
            char prev = word.charAt(i);
            if (isMascVowel(prev)) return false;
            if (isFemVowel(prev)) return true;
        }
        for (int i = pos + 1; i < end; i++) {
            char next = word.charAt(i);
            if (isMascVowel(next)) return false;
            if (isFemVowel(next)) return true;
        }
        return false;
    }
    private static String monWordToLatin(String word,int start,int end){
        boolean hasMasc=false,hasFem=false;
        for(int i=start;i<end;i++){
            char c=word.charAt(i);
            if(isMascVowel(c))hasMasc=true;
            else if(isFemVowel(c))hasFem=true;
        }
        StringBuilder b=new StringBuilder();
        for(int i=start;i<end;i++){
            char c=word.charAt(i);
            boolean front=(c=='\u182c'||c=='\u182d')&&isFrontVelar(word,start,end,i,hasMasc,hasFem);
            b.append(mongolCharLatin(c,front));
        }
        return b.toString();
    }
    /** Converts a Traditional Mongolian phrase into Kuribayashi Latin for indexed cross-reference fallback. */
    static String mongolPhraseToLatin(String phrase){
        if(phrase==null||phrase.isEmpty())return "";
        String clean=prepare(phrase,false);
        StringBuilder out=new StringBuilder(clean.length());
        int n=clean.length();
        for(int i=0;i<n;){
            char c=clean.charAt(i);
            if(c==' '||c=='\u202f'){
                boolean hasNnbsp=false;
                while(i<n&&(clean.charAt(i)==' '||clean.charAt(i)=='\u202f')){
                    if(clean.charAt(i)=='\u202f')hasNnbsp=true;
                    i++;
                }
                if(out.length()>0&&i<n)out.append(hasNnbsp?'-':' ');
            }else{
                int start=i++;
                while(i<n&&clean.charAt(i)!=' '&&clean.charAt(i)!='\u202f')i++;
                out.append(monWordToLatin(clean,start,i));
            }
        }
        return out.toString().trim();
    }
    private static boolean isMongolSpanChar(char c){
        return (c>='\u1820'&&c<='\u18aa')||(c>='\u180b'&&c<='\u180f')||c=='\u180e'||c=='\u202f'||c=='\u200c'||c=='\u200d'||c==' ';
    }
    static String effectiveDefinition(JSONObject row){
        String original=prepare(row.optString("definition"),false);
        String display=row.optString("resolved_definition");
        if(display.isEmpty())return original;
        String preparedDisplay=prepare(display,false);
        boolean isRedirect=original.indexOf('\u21d2')>=0||original.indexOf('\u2192')>=0||original.indexOf('\uff1d')>=0;
        if(display.contains("〈蒙古国〉")||(!isRedirect&&!preparedDisplay.equals(original)))return preparedDisplay;
        return original;
    }
    static String[] exampleTranslitVariants(JSONObject row,boolean ignoreCase){
        String eff=effectiveDefinition(row);
        if(eff.isEmpty())return new String[0];
        java.util.LinkedHashSet<String> forms=new java.util.LinkedHashSet<>();
        int n=eff.length();
        for(int i=0;i<n;){
            if(!isMongolSpanChar(eff.charAt(i))){i++;continue;}
            int start=i++;
            while(i<n&&isMongolSpanChar(eff.charAt(i)))i++;
            int s=start,e=i;
            while(s<e&&eff.charAt(s)==' ')s++;
            while(e>s&&eff.charAt(e-1)==' ')e--;
            boolean hasLetter=false;
            for(int k=s;k<e;k++){char c=eff.charAt(k);if(c>='\u1820'&&c<='\u18aa'){hasLetter=true;break;}}
            if(!hasLetter)continue;
            StringBuilder dash=new StringBuilder(),space=new StringBuilder();
            for(int p=s;p<e;){
                char c=eff.charAt(p);
                if(c==' '||c=='\u202f'){
                    boolean hasNnbsp=false;
                    while(p<e&&(eff.charAt(p)==' '||eff.charAt(p)=='\u202f')){if(eff.charAt(p)=='\u202f')hasNnbsp=true;p++;}
                    dash.append(hasNnbsp?'-':' ');
                    space.append(' ');
                }else{
                    int wStart=p++;
                    while(p<e&&eff.charAt(p)!=' '&&eff.charAt(p)!='\u202f')p++;
                    String tr=monWordToLatin(eff,wStart,p);
                    dash.append(tr);space.append(tr);
                }
            }
            String sDash=dash.toString().trim(),sSpace=space.toString().trim();
            if(!sDash.isEmpty())forms.add(ignoreCase?sDash.toLowerCase(Locale.ROOT):sDash);
            if(!sSpace.isEmpty()&&!sSpace.equals(sDash))forms.add(ignoreCase?sSpace.toLowerCase(Locale.ROOT):sSpace);
        }
        return forms.toArray(new String[0]);
    }
    // Keep in sync with search_variants in tools/build_dictionary_db.py.
    static String[] fieldVariants(JSONObject row,int field,boolean ignoreCase){
        String original=prepare(row.optString(FIELDS[field]),ignoreCase);
        // Explicit, search-only forms from the print review. Keep the headword unchanged.
        if(field==1 && row.has("transliteration_aliases")){
            String aliases=prepare(row.optString("transliteration_aliases"),ignoreCase);
            if(!aliases.isEmpty())return variants(original+" / "+aliases,field);
        }
        if(field==0){
            OptionalNForms forms=OptionalNForms.get(row);
            if(forms!=null){
                String plain=prepare(forms.plain,ignoreCase),nasal=prepare(forms.nasal,ignoreCase);
                return original.equals(plain)
                        ?new String[]{original,nasal}
                        :new String[]{original,plain,nasal};
            }
        }
        if(field!=3)return variants(original,field);
        String display=row.optString("resolved_definition");
        boolean isRedirect=original.indexOf('⇒')>=0||original.indexOf('→')>=0||original.indexOf('＝')>=0;
        if(!display.isEmpty()){
            String preparedDisplay=prepare(display,ignoreCase);
            boolean hasMnSense=display.contains("〈蒙古国〉");
            if(hasMnSense||(!isRedirect&&!preparedDisplay.equals(original))){
                java.util.LinkedHashSet<String> forms=new java.util.LinkedHashSet<>();
                if(hasMnSense)forms.add(original);
                forms.add(preparedDisplay);
                if(preparedDisplay.indexOf('\u202f')>=0)forms.add(preparedDisplay.replace('\u202f',' '));
                for(String sense:SENSE_SPLIT_PATTERN.split(preparedDisplay)){
                    String gloss=GLOSS_SPLIT_PATTERN.split(TAG_PAREN_PATTERN.matcher(sense).replaceAll(""),2)[0];
                    for(String term:gloss.split("，"))if(!term.trim().isEmpty())forms.add(term.trim());
                }
                return forms.toArray(new String[0]);
            }
        }
        if(original.indexOf('\u202f')>=0)return new String[]{original,original.replace('\u202f',' ')};
        return variants(original,field);
    }
    public static boolean matches(JSONObject row,String query,int scope,int mode,boolean ignoreCase){
        return matches(row,query,scope,mode,ignoreCase,false);
    }
    public static boolean matches(JSONObject row,String query,int scope,int mode,boolean ignoreCase,boolean fuzzy){
        return matches(row,query,scope,mode,ignoreCase,fuzzy,false);
    }
    public static boolean matches(JSONObject row,String query,int scope,int mode,boolean ignoreCase,boolean fuzzy,boolean foldCyrillic){
        return matches(row,new PreparedQuery(query,scope,mode,ignoreCase,fuzzy,foldCyrillic));
    }
    static boolean matches(JSONObject row,PreparedQuery pq){
        if(pq.rawTrimmed.isEmpty())return false;
        for(int i=0;i<FIELDS.length;i++){
            if(pq.scope!=0&&pq.scope!=i+1)continue;
            boolean fieldFold=pq.ignoreCase||(pq.foldCyrillic&&i==2);
            String target=i==1?pq.tq:(i==2?pq.cyrQ:pq.q);
            // Multiple Cyrillic variants are independent alternatives, not a joined word.
            String[] variants=fieldVariants(row,i,fieldFold);
            for(String v:variants)if(pq.fuzzy&&i==1?transliterationMatches(v,target,pq.mode):(pq.mode==0?v.startsWith(target):pq.mode==1?v.equals(target):pq.mode==2?v.endsWith(target):v.contains(target)))return true;
        }
        if(pq.scope==1&&pq.mode==3&&pq.hasMongol){
            for(String v:fieldVariants(row,3,pq.ignoreCase))if(v.contains(pq.q))return true;
        }
        if((pq.scope==0||pq.scope==2)&&pq.mode==3&&pq.hasAsciiTranslit){
            for(String v:exampleTranslitVariants(row,pq.ignoreCase)){
                if(pq.fuzzy?transliterationMatches(v,pq.tq,3):v.contains(pq.tq))return true;
            }
        }
        return false;
    }
    private static char equivalent(char c){
        if(c=='u')return 'o';if(c=='U')return 'O';
        if(c=='d')return 't';if(c=='g')return 'k';
        return c;
    }
    private static boolean transliterationMatches(String value,String query,int mode){
        int last=value.length()-query.length();if(last<0)return false;
        if(mode==1&&last!=0)return false;
        int first=mode==2?last:0,end=mode==0||mode==1?0:last;
        for(int offset=first;offset<=end;offset++){
            boolean matched=true;
            for(int i=0;i<query.length();i++){
                if(equivalent(value.charAt(offset+i))!=equivalent(query.charAt(i))){matched=false;break;}
            }
            if(matched)return true;
        }return false;
    }

    /** Keep the first sense visible when a headword also occurs in its own examples. */
    static int[] definitionFocus(JSONObject entry, String def, String query, int scope, boolean ignoreCase, boolean fuzzy) {
        int[] hit = findDefinitionMatch(def, query, scope, ignoreCase, fuzzy);
        if (hit == null) return null;
        // Test head fields individually. An exact match in the Chinese gloss still needs focus.
        for (int field = 1; field <= 3; field++) {
            if ((scope == 0 || scope == field) && matches(entry, query, field, 1, ignoreCase, fuzzy, true)) {
                return null;
            }
        }
        return hit;
    }

    /** Finds the [start, end) character span inside rendered definition text matching direct or Latin example queries. */
    static int[] findDefinitionMatch(String def, String rawQuery, int scope, boolean ignoreCase, boolean fuzzy) {
        if (def == null || def.isEmpty() || rawQuery == null) return null;
        String trimmed = prepare(rawQuery, false);
        if (trimmed.isEmpty()) return null;

        boolean mongolQuery = hasMongolScript(trimmed);
        if (scope == 0 || scope == 1 || scope == 3 || !mongolQuery) {
            boolean foldCase = ignoreCase || !mongolQuery;
            int[] direct = findDirectDefinitionMatch(def, trimmed, foldCase);
            if (direct != null) return direct;
        }
        if ((scope == 0 || scope == 2) && !mongolQuery) {
            String tq = prepare(TransliterationDisplay.toSearchAscii(rawQuery), ignoreCase);
            if (hasAsciiLetter(tq)) {
                return findMongolSpanTranslitMatch(def, tq, fuzzy);
            }
        }
        return null;
    }

    static boolean hasAsciiLetter(String s) {
        for (int i = 0; i < s.length(); i++) {
            char c = s.charAt(i);
            if ((c >= 'a' && c <= 'z') || (c >= 'A' && c <= 'Z')) return true;
        }
        return false;
    }

    private static int[] findDirectDefinitionMatch(String def, String rawQuery, boolean foldCase) {
        String qStrict = prepare(rawQuery, foldCase);
        if (qStrict.isEmpty()) return null;
        String qSpace = qStrict.indexOf('\u202f') >= 0 ? qStrict.replace('\u202f', ' ') : qStrict;

        int n = def.length();
        StringBuilder strict = new StringBuilder(n);
        StringBuilder spaced = new StringBuilder(n);
        int[] origStart = new int[n];
        int[] origEnd = new int[n];
        int len = 0;
        for (int i = 0; i < n; i++) {
            char c = def.charAt(i);
            if (isMongolSearchControl(c)) continue;
            char norm = (c >= '\u2010' && c <= '\u2015') || c == '\u2212' || c == '\uFF0D' ? '-' : c;
            if (foldCase) norm = Character.toLowerCase(norm);
            strict.append(norm);
            spaced.append(norm == '\u202f' ? ' ' : norm);
            origStart[len] = i;
            origEnd[len] = i + 1;
            len++;
        }
        String strictStr = strict.toString();
        int idx = strictStr.indexOf(qStrict);
        int qLen = qStrict.length();
        if (idx < 0 && hasMongolScript(rawQuery)) {
            idx = spaced.toString().indexOf(qSpace);
            qLen = qSpace.length();
        }
        if (idx < 0) return null;
        return new int[]{origStart[idx], origEnd[Math.min(len - 1, idx + qLen - 1)]};
    }

    private static int[] findMongolSpanTranslitMatch(String def, String tq, boolean fuzzy) {
        int n = def.length();
        int qLen = tq.length();
        for (int i = 0; i < n;) {
            if (!isMongolSpanChar(def.charAt(i))) { i++; continue; }
            int start = i++;
            while (i < n && isMongolSpanChar(def.charAt(i))) i++;
            int s = start, e = i;
            while (s < e && def.charAt(s) == ' ') s++;
            while (e > s && def.charAt(e - 1) == ' ') e--;
            boolean hasLetter = false;
            for (int k = s; k < e; k++) {
                char c = def.charAt(k);
                if (c >= '\u1820' && c <= '\u18aa') { hasLetter = true; break; }
            }
            if (!hasLetter) continue;

            int cap = (e - s) * 2 + 4;
            StringBuilder dash = new StringBuilder(cap), space = new StringBuilder(cap);
            int[] dS = new int[cap], dE = new int[cap], sS = new int[cap], sE = new int[cap];
            int dLen = 0, sLen = 0;
            for (int p = s; p < e;) {
                char c = def.charAt(p);
                if (c == ' ' || c == '\u202f') {
                    int sepStart = p;
                    boolean hasNnbsp = false;
                    while (p < e && (def.charAt(p) == ' ' || def.charAt(p) == '\u202f')) {
                        if (def.charAt(p) == '\u202f') hasNnbsp = true;
                        p++;
                    }
                    dash.append(hasNnbsp ? '-' : ' ');
                    dS[dLen] = sepStart; dE[dLen] = p; dLen++;
                    space.append(' ');
                    sS[sLen] = sepStart; sE[sLen] = p; sLen++;
                } else {
                    int wStart = p++;
                    while (p < e && def.charAt(p) != ' ' && def.charAt(p) != '\u202f') p++;
                    boolean hasMasc = false, hasFem = false;
                    for (int k = wStart; k < p; k++) {
                        char wc = def.charAt(k);
                        if (isMascVowel(wc)) hasMasc = true;
                        else if (isFemVowel(wc)) hasFem = true;
                    }
                    for (int k = wStart; k < p; k++) {
                        char wc = def.charAt(k);
                        boolean front = (wc == '\u182c' || wc == '\u182d') && isFrontVelar(def, wStart, p, k, hasMasc, hasFem);
                        String mapped = mongolCharLatin(wc, front);
                        for (int m = 0; m < mapped.length(); m++) {
                            char ch = mapped.charAt(m);
                            dash.append(ch); dS[dLen] = k; dE[dLen] = k + 1; dLen++;
                            space.append(ch); sS[sLen] = k; sE[sLen] = k + 1; sLen++;
                        }
                    }
                }
            }
            int dHit = findTranslitIndex(dash.toString(), tq, fuzzy);
            if (dHit >= 0) return new int[]{dS[dHit], dE[dHit + qLen - 1]};
            int sHit = findTranslitIndex(space.toString(), tq, fuzzy);
            if (sHit >= 0) return new int[]{sS[sHit], sE[sHit + qLen - 1]};
        }
        return null;
    }

    private static int findTranslitIndex(String value, String query, boolean fuzzy) {
        int last = value.length() - query.length();
        if (last < 0) return -1;
        if (!fuzzy) return value.indexOf(query);
        for (int offset = 0; offset <= last; offset++) {
            boolean ok = true;
            for (int i = 0; i < query.length(); i++) {
                if (equivalent(value.charAt(offset + i)) != equivalent(query.charAt(i))) { ok = false; break; }
            }
            if (ok) return offset;
        }
        return -1;
    }

    private static boolean hasCyrillicLetter(String s) {
        for (int i = 0; i < s.length(); i++) {
            char c = s.charAt(i);
            if ((c >= '\u0400' && c <= '\u04ff') || (c >= '\u0500' && c <= '\u052f')) return true;
        }
        return false;
    }

    /** Finds the [start, end) character span inside displayed transliteration text (Altaic or ASCII). */
    static int[] findTransliterationMatch(String displayTr, String rawQuery, int scope, boolean ignoreCase, boolean fuzzy) {
        if (displayTr == null || displayTr.isEmpty() || rawQuery == null) return null;
        if (scope != 0 && scope != 2) return null;
        String tq = prepare(TransliterationDisplay.toSearchAscii(rawQuery), ignoreCase);
        if (tq.isEmpty() || !hasAsciiLetter(tq)) return null;
        boolean keepUnderscore = tq.indexOf('_') >= 0;
        int[] direct = matchDisplayTranslit(displayTr, tq, ignoreCase, fuzzy, keepUnderscore, false);
        if (direct != null) return direct;
        if (displayTr.contains("(n)")) {
            return matchDisplayTranslit(displayTr, tq, ignoreCase, fuzzy, keepUnderscore, true);
        }
        return null;
    }

    private static int[] matchDisplayTranslit(String displayTr, String tq, boolean ignoreCase, boolean fuzzy, boolean keepUnderscore, boolean stripOptionalNParens) {
        int n = displayTr.length();
        StringBuilder norm = new StringBuilder(n + 8);
        int[] origStart = new int[n * 2 + 8];
        int[] origEnd = new int[n * 2 + 8];
        int len = 0;
        for (int i = 0; i < n; i++) {
            char c = displayTr.charAt(i);
            if (c == '\'' || c == '`' || c == '*') continue;
            if (!keepUnderscore && c == '_') continue;
            if (stripOptionalNParens && c == '(' && i + 2 < n && displayTr.charAt(i + 1) == 'n' && displayTr.charAt(i + 2) == ')') {
                norm.append('n');
                origStart[len] = i;
                origEnd[len] = i + 3;
                len++;
                i += 2;
                continue;
            }
            String mapped;
            if ((c >= '\u2010' && c <= '\u2015') || c == '\u2212' || c == '\uFF0D') {
                mapped = "-";
            } else if (c == 'D') {
                mapped = "d";
            } else if (c == 'T') {
                mapped = "t";
            } else if (c == 'K') {
                mapped = "k";
            } else if (c == 'C') {
                mapped = "c";
            } else if (c < 128 && c != 'x' && c != 'X') {
                mapped = String.valueOf(c);
            } else {
                mapped = TransliterationDisplay.toSearchAscii(String.valueOf(c));
            }
            if (ignoreCase) mapped = mapped.toLowerCase(Locale.ROOT);
            for (int m = 0; m < mapped.length(); m++) {
                norm.append(mapped.charAt(m));
                origStart[len] = i;
                origEnd[len] = i + 1;
                len++;
            }
        }
        int hit = findTranslitIndex(norm.toString(), tq, fuzzy);
        if (hit < 0) return null;
        return new int[]{origStart[hit], origEnd[Math.min(len - 1, hit + tq.length() - 1)]};
    }

    /** Finds the [start, end) character span inside displayed Cyrillic text (case-insensitive). */
    static int[] findCyrillicMatch(String displayCyr, String rawQuery, int scope) {
        if (displayCyr == null || displayCyr.isEmpty() || rawQuery == null) return null;
        if (scope != 0 && scope != 3) return null;
        if (!hasCyrillicLetter(rawQuery)) return null;
        String q = prepare(rawQuery, true);
        if (q.isEmpty()) return null;
        int[] direct = matchDisplayCyrillic(displayCyr, q, false);
        if (direct != null) return direct;
        if (displayCyr.indexOf('(') >= 0) {
            return matchDisplayCyrillic(displayCyr, q, true);
        }
        return null;
    }

    private static int[] matchDisplayCyrillic(String displayCyr, String q, boolean stripParens) {
        int n = displayCyr.length();
        StringBuilder norm = new StringBuilder(n);
        int[] origStart = new int[n];
        int[] origEnd = new int[n];
        int len = 0;
        for (int i = 0; i < n; i++) {
            char c = displayCyr.charAt(i);
            if (stripParens && (c == '(' || c == ')')) continue;
            char folded = (c >= '\u2010' && c <= '\u2015') || c == '\u2212' || c == '\uFF0D' ? '-' : Character.toLowerCase(c);
            norm.append(folded);
            origStart[len] = i;
            origEnd[len] = i + 1;
            len++;
        }
        int idx = norm.toString().indexOf(q);
        if (idx < 0) return null;
        int start = origStart[idx];
        int end = origEnd[Math.min(len - 1, idx + q.length() - 1)];
        if (stripParens && end < n && displayCyr.charAt(end) == ')') end++;
        return new int[]{start, end};
    }

    /** Finds the [start, end) character span inside displayed Traditional Mongolian headword text. */
    static int[] findMongolianHeadMatch(JSONObject entry, String displayMon, String rawQuery, int scope) {
        if (displayMon == null || displayMon.isEmpty() || rawQuery == null) return null;
        if (scope != 0 && scope != 1) return null;
        if (!hasMongolScript(rawQuery)) return null;
        int[] direct = findDirectDefinitionMatch(displayMon, rawQuery, false);
        if (direct != null) return direct;
        OptionalNForms forms = entry == null ? null : OptionalNForms.get(entry);
        if (forms != null) {
            String q = prepare(rawQuery, false);
            if (!q.isEmpty() && prepare(forms.nasal, false).contains(q)) {
                return new int[]{0, displayMon.length()};
            }
        }
        return null;
    }
}
