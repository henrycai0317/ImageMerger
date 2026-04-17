# ImageMerger

![預覽](docs/ImageMerger.png)

一款使用 **Kotlin + Compose Desktop** 打造的跨平台截圖合併工具。支援拖曳、貼上、排序，一鍵將多張圖片水平或垂直合併，適合整理教學截圖、聊天記錄或長截圖。

## 功能特色

- 拖曳圖片檔案至視窗即可載入
- 支援 `⌘V` / `Ctrl+V` 從剪貼簿貼上圖片
- 可拖曳重新排序清單中的圖片
- 水平（`+append`）與垂直（`-append`）兩種合併方向
- 即時預覽合併結果
- 採用 Catppuccin Mocha 深色配色

## Demo

![操作示範](docs/ImageMerger.gif)

## 需求

- JDK 17+
- macOS / Windows / Linux

## 開發與執行

```bash
# 執行應用程式
./gradlew run

# 打包 macOS DMG
./gradlew packageDmg
```

產出檔案位於 `build/compose/binaries/`。

## 技術棧

- Kotlin 2.0.20
- Compose Desktop 1.7.0
- Material 3
- Kotlinx Coroutines

## 專案結構

```
ImageMerger/
├── src/main/kotlin/Main.kt    # 主程式與 UI
├── icons/                      # 應用程式圖示資源
├── docs/                       # README 素材
└── build.gradle.kts
```
