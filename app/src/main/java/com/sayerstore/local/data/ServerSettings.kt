package com.sayerstore.local.data
import android.content.Context
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.flow.first
private val Context.serverStore by preferencesDataStore(name="sayer_server")
class ServerSettings(private val context:Context) {
 private val urlKey=stringPreferencesKey("server_url")
 private val tokenKey=stringPreferencesKey("session_token")
 suspend fun getServerUrl()=context.serverStore.data.first()[urlKey].orEmpty()
 suspend fun saveServerUrl(value:String){context.serverStore.edit{it[urlKey]=value.trim().trimEnd('/')}}
 suspend fun getToken()=context.serverStore.data.first()[tokenKey].orEmpty()
 suspend fun saveToken(value:String){context.serverStore.edit{it[tokenKey]=value}}
 suspend fun clearToken(){context.serverStore.edit{it.remove(tokenKey)}}
}
