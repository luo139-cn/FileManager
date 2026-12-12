# 文件管理器

一个简洁的安卓文件管理器，最低支持 Android 5.0 (API 21)。

## 功能

- 📁 浏览目录、进入/返回上级（支持存储根目录、下载目录快捷入口）
- 📄 文件/文件夹列表（图标区分、大小、日期）
- 📂 点击文件：文本/图片/音视频/PDF/APK 等调用系统应用打开
- ✂️ 长按多选：复制、剪切、粘贴、删除
- ➕ 新建文件夹、重命名
- 🔍 当前目录搜索
- 🔃 排序（名称/大小/日期）
- ⚙️ 自动处理 Android 6+ 运行时权限、Android 11+ 全部文件访问权限

## 编译

```bash
./gradlew assembleRelease
```

产物：`app/build/outputs/apk/release/app-release-unsigned.apk`

也可以直接去 Releases 下载每次自动编译好的 APK。
