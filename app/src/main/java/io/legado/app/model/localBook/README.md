# 书籍文件导入解析

* BaseLocalBookParse.kt 本地书籍解析接口
* DeviceBookScanner.kt 发现存储根目录并递归扫描
* LocalBook.kt 导入解析总入口
* LocalBookStorage.kt 书籍保存路径
* UnifiedTxtTocNormalizer.kt 识别标题候选、统一 TXT 章节标记并选择目录规则。先去除章号后的分隔符，再按标题正文的标点、对话和长度过滤叙述句。已有标记须从 1 连续编号。
* MobiFile.kt 解析 MOBI、AZW 和 AZW3
* TextFile.kt 解析txt
* EpubFile.kt 解析epub
* PdfFile.kt 解析pdf 纯图片形式
* UmdFile.kt 解析umd
