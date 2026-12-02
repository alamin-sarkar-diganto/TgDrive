package com.dev.alamin.tgdrive.app.ui.theme

// No custom Shapes in this project — on purpose.
//
// In this Material 3 version the Shapes constructor, Shapes().copy()
// AND Shapes.copy() are ALL internal and do not compile from app code
// (verified by three failed builds: v1.1, v1.1.3, v1.1.4).
//
// So the theme uses Material 3's default shapes, which already match the
// house rule: extraSmall 4dp, small 8dp, medium 12dp, large 16dp,
// extraLarge 28dp (large cards). Buttons and small icon cards use full
// pills via RoundedCornerShape(50) where they are built — never a literal
// 50% radius on a large card, it renders as an oval and clips text.
//
// If a future Material 3 update makes Shapes public again, custom shapes
// can come back here as a @Composable fun tgDriveShapes() built with
// MaterialTheme.shapes.copy(...).
