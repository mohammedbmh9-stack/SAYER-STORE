package com.sayerstore.local.ui.theme
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
private val Light = lightColorScheme(primary=Color(0xFF315ED5),secondary=Color(0xFF0E9E9A),tertiary=Color(0xFFFF9F43),background=Color(0xFFF6F8FC),surface=Color.White,onBackground=Color(0xFF172033),onSurface=Color(0xFF172033))
private val Dark = darkColorScheme(primary=Color(0xFF9CB4FF),secondary=Color(0xFF73D5D0),tertiary=Color(0xFFFFC078),background=Color(0xFF101522),surface=Color(0xFF1B2434))
@Composable fun SayerTheme(content:@Composable ()->Unit) { MaterialTheme(colorScheme=if(isSystemInDarkTheme()) Dark else Light,content=content) }
