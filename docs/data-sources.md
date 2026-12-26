# 数据来源与致谢 / Data Sources & Acknowledgements

Toli 蒙汉词典项目致力于保留传统蒙古文竖排正字法与现代喀尔喀西里尔对应检索，其基础语料与长期修订依托以下词典编纂工作与公开参考资源。

## 核心基础语料

- **Web 版《蒙汉词典》**
  - 来源：<http://hkuri.cneas.tohoku.ac.jp/p01/mongol/list?groupId=12>
  - 纸本为内蒙古大学蒙古学研究院蒙古语文研究所编《蒙汉词典（增订本）》，内蒙古大学出版社，1999 年。
  - 据《Web 版〈蒙汉词典〉使用说明》（2020 年 10 月 20 日，第 2、18 页），电子化项目由日本东北大学东北亚研究中心与内蒙古大学蒙古学学院共同研发，ALMAS 提供技术支持。
  - Toli 从 Web 版整理主体词头、转写、音标、汉语释义及录音，再对部分条目独立校订、增补。
  - 缺失语音：缺少录音的词条未用近似词录音或 AI 合成语音替补。

## 交叉核验与词义参考来源

《蒙汉词典》（第三版）纸本用于核对部分词形、转写、音标及释义。

在保持原库词头与稳定 ID 锚点的前提下，项目后续针对西里尔对应补全、正字法统一、现代词汇增补及地区用法标签，参考了以下词典资料的交叉比对：

1. **《蒙古语大详解词典》（Монгол хэлний их тайлбар толь）** — 蒙古国科学院语言文学研究所（<https://mongoltoli.mn/>）：用于喀尔喀西里尔拼写核验及蒙古国现行词汇释义对齐。
2. **《水晶词典》（Bolor Toli）** — Bolorsoft LLC（<https://bolor-toli.com/>）：用于现代蒙古国多语词义与日常高频用法对照。
3. **维基词典蒙古语词条（Wiktionary）**（<https://mn.wiktionary.org/>）：用于补充核对双形态词形与西里尔拼写差异。

## GitHub 校对资料

- [suragch/mongolian-datasets](https://github.com/suragch/mongolian-datasets) 中 Greg Eck 和 Mazaalai 的数据用于核对传统蒙古文与西里尔文对应关系。
- [mongol-surah/toli-audios](https://github.com/mongol-surah/toli-audios) 仅使用词头编号表定位词条。Toli 的离线语音没有使用该仓库的录音。
- [nyambayar0118/artificial_intelligence_project](https://github.com/nyambayar0118/artificial_intelligence_project) 中的蒙古语释义快照用于核对义项与例证，和原词典同源时只计作一份依据。

## 致谢与独立声明

谨向原词典编纂者、语料整理与发音录制人员，以及上述网站的技术开发与维护团队致谢。

本项目为独立开源工程实践，并非上述任何词典网站或学术机构的官方应用，亦不代表原作者或机构的背书。关于各类资料的授权与再分发边界，请查阅 [THIRD_PARTY_NOTICES.md](../THIRD_PARTY_NOTICES.md)。
