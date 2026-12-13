// SPDX-License-Identifier: GPL-3.0-only
package io.github.iqonli.abiliauth.ui
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
@Composable fun AuthTheme(content: @Composable ()->Unit) {
    val colors=if(isSystemInDarkTheme()) darkColors(primary=Color(0xFFB6C4FF),secondary=Color(0xFFAAC8D9),background=Color(0xFF12141B),surface=Color(0xFF1C1F29),onSurface=Color(0xFFE5E8F2))
    else lightColors(primary=Color(0xFF4059AD),primaryVariant=Color(0xFF304384),secondary=Color(0xFF426879),background=Color(0xFFF4F5F9),surface=Color.White,onSurface=Color(0xFF202534))
    MaterialTheme(colors=colors,typography=Typography(
        h5=TextStyle(fontSize=24.sp,fontWeight=FontWeight.SemiBold),h6=TextStyle(fontSize=20.sp,fontWeight=FontWeight.SemiBold),
        subtitle1=TextStyle(fontSize=16.sp,fontWeight=FontWeight.Medium),body1=TextStyle(fontSize=15.sp,lineHeight=23.sp),
        body2=TextStyle(fontSize=14.sp,lineHeight=21.sp),caption=TextStyle(fontSize=12.sp,lineHeight=18.sp),button=TextStyle(fontSize=14.sp,fontWeight=FontWeight.Medium)),
        shapes=Shapes(RoundedCornerShape(4.dp),RoundedCornerShape(8.dp),RoundedCornerShape(8.dp)),content=content)
}
