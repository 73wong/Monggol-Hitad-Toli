package org.example.mongoldictionary;
import org.json.JSONObject;

/** Read already resolved values from the finished catalog. */
final class ReferenceDefinitions {
 static String text(JSONObject row){return row.optString("resolved_definition",row.optString("definition"));}
 static String ipa(JSONObject row){
  String v=row.optString("pronunciation").trim();
  return v.isEmpty()?row.optString("resolved_pronunciation").trim():v;
 }
 static String audioFile(JSONObject row){
  String v=row.optString("audio_file").trim();
  return v.isEmpty()?row.optString("resolved_audio_file").trim():v;
 }
}
