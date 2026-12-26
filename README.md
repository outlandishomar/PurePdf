<div align="center">

  <img width="160" alt="PurePDF Logo" src="https://github.com/user-attachments/assets/4e5cdd1f-0918-4cd9-bd4f-133e703069f9" />

  <h1>PurePDF</h1>

  <p><strong>A fast, lightweight, and all-in-one PDF Viewer & Toolkit for Android.</strong></p>

  <p>
    <a href="https://android.com"><img src="https://img.shields.io/badge/Platform-Android-3DDC84?style=flat-square&logo=android&logoColor=white" alt="Platform" /></a>
    <a href="https://kotlinlang.org"><img src="https://img.shields.io/badge/Language-Kotlin-7F52FF?style=flat-square&logo=kotlin&logoColor=white" alt="Kotlin" /></a>
    <a href="LICENSE"><img src="https://img.shields.io/badge/License-GPLv3-blue?style=flat-square" alt="License" /></a>
  </p>

  <p>
    PurePDF combines a distraction-free reading experience with a powerful suite of built-in PDF manipulation tools. 
    100% open-source, completely offline, and requires zero unnecessary permissions.
  </p>

</div>

---

## Download

<div align="center">
  <a href="https://play.google.com/store/apps/details?id=com.outlandishomar.purepdf">
    <img src="https://play.google.com/intl/en_us/badges/static/images/badges/en_badge_web_generic.png" alt="Get it on Google Play" height="80" />
  </a>
</div>

> Prefer direct APK installation? You can always grab the latest signed APK from the [GitHub Releases](../../releases) page.

---

## Features Deep-Dive

PurePDF takes standard PDF viewing to the next level with a revamped, modern UI/UX and an integrated toolkit to handle all your document needs in one place.

### Built-in PDF Toolkit
No need to install separate apps or upload your private documents to online converters. PurePDF includes a dedicated **Tools** tab that processes everything locally on your device:
* **Scan:** Take pictures of paper pages with the camera. PurePDF finds each page's edges by itself, straightens it, and cleans it up so it looks like a photocopy, then saves them all as one PDF. You can fix the edges, turn, remove, or reorder pages before saving.
* **Pages:** Merge PDFs, split pages into a new file, delete pages, rotate them, and drag them into order.
* **Compress:** Make a PDF smaller at one of three levels; the text stays sharp.
* **Convert:** Turn photos into a PDF, or save each page of a PDF as an image.

Every tool works the same way: pick the file, choose an option or two, and tap one button. The result is saved in **Downloads/PurePdf** and shows up in Recent. Locked PDFs ask for their password first.

The tools need Android 7 or newer.

---

### Smooth Reading Experience
Built on a rock-solid viewing engine, PurePDF offers everything you need for comfortable reading:
* **Full-Text Search & Selection:** Quickly search for keywords inside documents and copy text with ease.
* **Bookmarks & History:** Add, remove, and manage bookmarks, while automatically remembering the last read page for every document.
* **Flexible Viewing Modes:** Switch between vertical, horizontal, or single-page scroll modes, with zoom controls, rotation lock, and full-screen support.
* **Eye Comfort & Themes:** Clean **Light and Dark modes**, night-light overlay (with optional automatic scheduling), high-contrast mode, and custom accent color themes.
* **Quick Organization:** Search through your **Recent Files**, filter favorites, switch between list/grid views, and easily share or print PDFs.

---

## 100% Local & Privacy-First

Your documents are your business.
* **Offline Processing:** All viewing, merging, splitting, and conversions happen directly on your phone.
* **Zero Tracking:** No analytics, no ads, no cloud uploads, and no internet permissions required.

---

## Support & Contribute

PurePDF is completely free and open-source. If you find the app valuable and want to support its maintenance and new features:

<div align="center">
  <a href="https://ko-fi.com/outlandishomar">
    <img src="https://ko-fi.com/img/githubbutton_sm.svg" alt="Support me on Ko-fi" height="40" />
  </a>
</div>

<br />

You can also support the project for free:
* **Star this repository** on GitHub to help others discover PurePDF.
* **Leave a review** on [Google Play](https://play.google.com/store/apps/details?id=com.outlandishomar.purepdf) — it helps tremendously with store visibility.
* **Report bugs or suggest features** by opening an [Issue](../../issues).
* **Contribute code** via [Pull Requests](../../pulls).

---

## Credits & Acknowledgments

PurePDF is a fork of [Sav PDF Viewer Pro](https://github.com/Sav22999/Sav-PDF-Viewer-Pro) originally developed by **Saverio Morelli**. This project builds upon its core PDF viewer engine by introducing a redesigned UI/UX and a comprehensive suite of built-in PDF manipulation tools.

The **Tools** tab runs on [PdfBox-Android](https://github.com/TomRoush/PdfBox-Android), a port of [Apache PDFBox](https://pdfbox.apache.org/) (Apache-2.0).

**Scan** is built on the page detection and image cleanup of [FairScan](https://github.com/pynicolas/FairScan) and its [segmentation model](https://github.com/pynicolas/fairscan-segmentation-model) (both GPL-3.0), running on [OpenCV](https://opencv.org/) and [LiteRT](https://ai.google.dev/edge/litert) (both Apache-2.0).

---

## License

This project is licensed under the **GNU General Public License v3.0 (GPLv3)** – see the [LICENSE](LICENSE) file for details.
