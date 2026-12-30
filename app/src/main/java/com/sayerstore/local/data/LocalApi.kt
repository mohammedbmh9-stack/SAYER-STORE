package com.sayerstore.local.data
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
data class ApiReply(val status:Int,val body:JSONObject){val ok get()=status in 200..299}
class LocalApi(private val settings:ServerSettings) {
 suspend fun request(method:String,path:String,payload:JSONObject?=null,authenticated:Boolean=false):ApiReply=withContext(Dispatchers.IO){
  val base=settings.getServerUrl().trimEnd('/')
  require(base.startsWith("https://")){"يلزم عنوان HTTPS موثوق للخادم المحلي."}
  val connection=(URL(base+path).openConnection() as HttpURLConnection).apply{
   requestMethod=method;connectTimeout=8000;readTimeout=12000
   setRequestProperty("Accept","application/json")
   if(payload!=null){doOutput=true;setRequestProperty("Content-Type","application/json; charset=utf-8")}
  }
  if(authenticated){val token=settings.getToken();require(token.isNotBlank()){"انتهت الجلسة. سجّل الدخول مجدداً."};connection.setRequestProperty("Authorization","Bearer $token")}
  try {
   if(payload!=null)connection.outputStream.use{it.write(payload.toString().toByteArray(Charsets.UTF_8))}
   val code=connection.responseCode
   val stream=if(code in 200..299)connection.inputStream else connection.errorStream
   val text=stream?.bufferedReader()?.use{it.readText()}.orEmpty()
   ApiReply(code,if(text.isBlank())JSONObject() else JSONObject(text))
  } finally {connection.disconnect()}
 }
}
