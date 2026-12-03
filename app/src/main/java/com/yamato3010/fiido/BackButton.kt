package com.yamato3010.fiido

import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.Icon
import androidx.compose.runtime.Composable

@Composable
internal fun BackButton(onClick: () -> Unit) {
    FilledTonalIconButton(onClick = onClick, shape = CircleShape) {
        Icon(FiidoIcons.ArrowBack, contentDescription = "戻る")
    }
}
