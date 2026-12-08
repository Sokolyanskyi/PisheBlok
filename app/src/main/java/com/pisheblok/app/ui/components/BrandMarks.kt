package com.pisheblok.app.ui.components

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PathFillType
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.path
import androidx.compose.ui.unit.dp

/**
 * Фирменный знак «холодильник» — тот же сюжет, что в launcher-иконке:
 * двухдверный корпус, щель морозилки и тонкие ручки вырезаны (evenOdd),
 * поэтому знак красится одним цветом и читается на любом фоне.
 * Толщины деталей чуть крупнее launcher-версии: знак живёт на 18–20dp.
 */
val FridgeMark: ImageVector by lazy {
    ImageVector.Builder(
        name = "FridgeMark",
        defaultWidth = 24.dp,
        defaultHeight = 24.dp,
        viewportWidth = 24f,
        viewportHeight = 24f,
    ).apply {
        // Верхняя дверца (морозилка) + вырез ручки.
        path(fill = SolidColor(Color.White), pathFillType = PathFillType.EvenOdd) {
            moveTo(8.6f, 1.8f)
            lineTo(15.4f, 1.8f)
            arcTo(2.6f, 2.6f, 0f, isMoreThanHalf = false, isPositiveArc = true, x1 = 18f, y1 = 4.4f)
            lineTo(18f, 8f)
            arcTo(0.6f, 0.6f, 0f, isMoreThanHalf = false, isPositiveArc = true, x1 = 17.4f, y1 = 8.6f)
            lineTo(6.6f, 8.6f)
            arcTo(0.6f, 0.6f, 0f, isMoreThanHalf = false, isPositiveArc = true, x1 = 6f, y1 = 8f)
            lineTo(6f, 4.4f)
            arcTo(2.6f, 2.6f, 0f, isMoreThanHalf = false, isPositiveArc = true, x1 = 8.6f, y1 = 1.8f)
            close()
            moveTo(15.35f, 3.8f)
            arcTo(0.45f, 0.45f, 0f, isMoreThanHalf = false, isPositiveArc = true, x1 = 16.25f, y1 = 3.8f)
            lineTo(16.25f, 6.2f)
            arcTo(0.45f, 0.45f, 0f, isMoreThanHalf = false, isPositiveArc = true, x1 = 15.35f, y1 = 6.2f)
            close()
        }
        // Нижняя дверца + вырез ручки.
        path(fill = SolidColor(Color.White), pathFillType = PathFillType.EvenOdd) {
            moveTo(6.6f, 9.4f)
            lineTo(17.4f, 9.4f)
            arcTo(0.6f, 0.6f, 0f, isMoreThanHalf = false, isPositiveArc = true, x1 = 18f, y1 = 10f)
            lineTo(18f, 19.6f)
            arcTo(2.6f, 2.6f, 0f, isMoreThanHalf = false, isPositiveArc = true, x1 = 15.4f, y1 = 22.2f)
            lineTo(8.6f, 22.2f)
            arcTo(2.6f, 2.6f, 0f, isMoreThanHalf = false, isPositiveArc = true, x1 = 6f, y1 = 19.6f)
            lineTo(6f, 10f)
            arcTo(0.6f, 0.6f, 0f, isMoreThanHalf = false, isPositiveArc = true, x1 = 6.6f, y1 = 9.4f)
            close()
            moveTo(15.35f, 11f)
            arcTo(0.45f, 0.45f, 0f, isMoreThanHalf = false, isPositiveArc = true, x1 = 16.25f, y1 = 11f)
            lineTo(16.25f, 16.4f)
            arcTo(0.45f, 0.45f, 0f, isMoreThanHalf = false, isPositiveArc = true, x1 = 15.35f, y1 = 16.4f)
            close()
        }
    }.build()
}