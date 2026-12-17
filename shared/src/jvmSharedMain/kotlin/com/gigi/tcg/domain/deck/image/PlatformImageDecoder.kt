// 平台图片解码：字节 → PixelImage（已处理 EXIF 方向、最大边限制 ≤ 2000px）。
// Android 用 BitmapFactory（+ ExifInterface 旋转）；桌面用 ImageIO。

package com.gigi.tcg.domain.deck.image

/** 解码失败 / 非图片返回 null */
expect fun decodeDeckImageBytes(bytes: ByteArray): PixelImage?