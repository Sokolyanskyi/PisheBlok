package com.pisheblok.app.ui.theme

import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Shapes
import androidx.compose.ui.unit.dp

/**
 * Два уровня форм, намеренно:
 *  - контролы Material (поля, кнопки, диалоги) берут радиуса отсюда;
 *  - контейнеры-карточки — из [Blok.card] / [Blok.cardSmall] / [Blok.hero].
 * Значения согласованы: extraLarge здесь совпадает с радиусом карточки.
 */
val PisheBlokShapes = Shapes(
    extraSmall = RoundedCornerShape(8.dp),
    small = RoundedCornerShape(12.dp),
    medium = RoundedCornerShape(16.dp),
    large = RoundedCornerShape(24.dp),
    extraLarge = RoundedCornerShape(28.dp),
)
