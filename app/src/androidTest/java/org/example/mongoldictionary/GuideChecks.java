package org.example.mongoldictionary;
import android.content.*;
import android.content.res.Configuration;
import org.json.*;
import java.util.*;
public final class GuideChecks {
 static void check(boolean yes){if(!yes)throw new AssertionError("guide/language check failed");}
 public static void run(Context app)throws Exception{
  String name="guide-check-"+UUID.randomUUID();
  Context isolated=new ContextWrapper(app){@Override public SharedPreferences getSharedPreferences(String n,int mode){return app.getSharedPreferences(name,mode);}};
  SharedPreferences prefs=isolated.getSharedPreferences("ui",0);
  try{
   prefs.edit().putString("language","en").commit();check(UiText.language(isolated).equals("en"));check(UiText.get(isolated,"输入与转写指南").equals("Input & transliteration guide"));
   prefs.edit().putString("language","zh").commit();check(UiText.language(isolated).equals("zh"));
   prefs.edit().putString("language","system").commit();
   for(String tag:new String[]{"en","zh"}){
    Configuration cfg=new Configuration(app.getResources().getConfiguration());cfg.setLocale(Locale.forLanguageTag(tag));Context configured=app.createConfigurationContext(cfg);
    Context test=new ContextWrapper(configured){@Override public SharedPreferences getSharedPreferences(String n,int mode){return prefs;}};
    check(UiText.language(test).equals(tag));
   }
   try(java.io.InputStream in=app.getAssets().open("input-guide.json")){
    JSONObject data=new JSONObject(new String(DictionaryStore.read(in,200000),"UTF-8"));
    for(String collection:new String[]{"sections","marks","groups"}){
     JSONArray rows=data.getJSONArray(collection);
     check(rows.length()>0);
     for(int i=0;i<rows.length();i++){
      JSONObject row=rows.getJSONObject(i);
      for(String lang:new String[]{"zh","en"})check(!row.getString("title_"+lang).isEmpty());
      if(collection.equals("marks")){
       for(String key:new String[]{"sym","zh","en"})check(!row.getString(key).isEmpty());
      }else{
       boolean guide=collection.equals("sections");
       JSONArray items=row.getJSONArray(guide?"items":"rows");
       check(items.length()>0);
       for(int j=0;j<items.length();j++){
        for(String key:guide?new String[]{"lead_zh","lead_en","zh","en"}:new String[]{"mon","altaic","kuri"})
         check(!items.getJSONObject(j).getString(key).isEmpty());
       }
      }
     }
    }
   }
  }finally{app.deleteSharedPreferences(name);}
 }
}
