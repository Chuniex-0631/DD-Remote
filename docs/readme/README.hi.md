<!-- SPDX-FileCopyrightText: 2026 ybblab -->
<!-- SPDX-License-Identifier: Apache-2.0 -->

<div align="center">

<img src="../../design/logo-mark.svg" alt="DD-Remote" width="84" />

# DD-Remote

अपने Android फ़ोन के ऐप कंप्यूटर, टैबलेट या किसी दूसरे फ़ोन से, कभी भी और कहीं भी इस्तेमाल करें।<br />
रूट की ज़रूरत नहीं · VPN स्लॉट खाली रहता है · अलग सर्वर की ज़रूरत नहीं

[डाउनलोड](https://github.com/ybblab/DD-Remote/releases) · [आधिकारिक वेबसाइट](https://dd-remote.ybblab.com)

[![License](https://img.shields.io/badge/license-Apache--2.0-2563EB?style=flat-square)](../../LICENSE)
![Host](https://img.shields.io/badge/host-Android_13%2B-22A06B?style=flat-square)
![Controller](https://img.shields.io/badge/controller-macOS_%C2%B7_Windows_%C2%B7_Linux_%C2%B7_Android_%C2%B7_iOS-16181D?style=flat-square)

[简体中文](../../README.md) · [English](README.en.md) · [日本語](README.ja.md) · [한국어](README.ko.md) · [Español](README.es.md) · [Deutsch](README.de.md) · [Français](README.fr.md) · **हिन्दी** · [Bahasa Indonesia](README.id.md) · [Português (Brasil)](README.pt-BR.md) · [Русский](README.ru.md)

<br />

<img src="../../assets/images/host-home.zh.png" width="250" alt="Android होस्ट" />&nbsp;&nbsp;&nbsp;&nbsp;<img src="../../assets/images/controller-home.zh.png" width="250" alt="कंट्रोलर में वर्चुअल डेस्कटॉप" />

</div>

## सुविधाएँ

- **फ़ोन लॉक होने पर भी रिमोट ऐक्सेस।** ऐप अलग वर्चुअल स्क्रीन पर चलते हैं। फ़ोन की असली स्क्रीन बंद रहती है और उसके स्पीकर से मीडिया की आवाज़ नहीं आती।
- **रूट की ज़रूरत नहीं।** वायरलेस डीबगिंग, नेटवर्क डीबगिंग, Shizuku या रूट में से कोई एक तरीका चुनें।
- **सिर्फ़ वे ऐप जिन्हें आप अनुमति दें।** जिन ऐप को आप नहीं चुनते, उनकी स्क्रीन स्ट्रीम नहीं होती और वे रिमोट इनपुट स्वीकार नहीं करते।
- **जहाँ संभव हो, सीधा कनेक्शन।** एक ही Wi-Fi नेटवर्क पर सीधे जुड़ें या इंटरनेट पर WebRTC से पीयर-टू-पीयर कनेक्शन बनाएँ। सीधा कनेक्शन न बन पाने पर एन्क्रिप्टेड रिले इस्तेमाल होता है।
- **अलग सर्वर की ज़रूरत नहीं।** Tailscale ऐप में ही मौजूद है। इसे अलग से इंस्टॉल करने की ज़रूरत नहीं है, VPN स्लॉट खाली रहता है और DD-Remote खाते की ज़रूरत नहीं पड़ती।
- **पाँच प्लेटफ़ॉर्म पर एक जैसा इंटरफ़ेस।** macOS, Windows, Linux, Android और iOS के कंट्रोलर एक ही इंटरफ़ेस इस्तेमाल करते हैं।

## यह कैसे काम करता है

<p align="center"><img src="../../assets/images/how-it-works.zh.svg" width="880" alt="कंट्रोलर और Android होस्ट के बीच इनपुट और वीडियो के रास्ते" /></p>

<p align="center"><img src="../../assets/images/network-paths.zh.svg" width="880" alt="एक ही Wi-Fi पर सीधा कनेक्शन, पीयर-टू-पीयर कनेक्शन और एन्क्रिप्टेड रिले के तीन रास्ते" /></p>

होस्ट इंजन को Android के shell उपयोगकर्ता के रूप में चलाता है। इंजन वर्चुअल स्क्रीन बनाता है, हार्डवेयर से वीडियो एन्कोड करता है और इनपुट भेजता है। Tailscale डिवाइसों को एक-दूसरे को ढूँढने में मदद करता है और उनके बीच वीडियो स्ट्रीम एन्क्रिप्टेड रहती है। [आर्किटेक्चर गाइड (अंग्रेज़ी में)](../en/remote.md) देखें।

## सुरक्षा

- पेयर करने के लिए सुरक्षा कोड का मिलान करें, एक बार इस्तेमाल होने वाला पेयरिंग कोड डालें और ऐक्सेस पासवर्ड से पुष्टि करें।
- लगातार पाँच बार गलत पासवर्ड डालने पर कंट्रोलर अपने आप हटा दिया जाता है।
- रिमोट ऐक्सेस के दौरान फ़ोन पर एक नोटिफ़िकेशन बना रहता है। एक टैप से कनेक्शन काट सकते हैं। नोटिफ़िकेशन हटाने पर रिमोट ऐक्सेस बंद हो जाता है।
- कनेक्शन और संवेदनशील अनुमतियों के लॉग फ़ोन पर एन्क्रिप्ट करके रखे जाते हैं। उन्हें बदला या मिटाया नहीं जा सकता।

सुरक्षा संबंधी कमियों की निजी तौर पर रिपोर्ट करने के लिए [SECURITY.md](../../SECURITY.md) के निर्देश देखें।

## शुरुआत करें

1. [Releases](https://github.com/ybblab/DD-Remote/releases) से डाउनलोड करें। फ़ोन (Android 13 या नया) पर `Host` इंस्टॉल करें और जिस डिवाइस से उसे चलाएँगे उस पर `Controller` इंस्टॉल करें।
2. अनुमतियाँ देने और डिवाइस पेयर करने के लिए [वेबसाइट की गाइड](https://dd-remote.ybblab.com/download/) देखें। iOS के लिए [ऐप को ख़ुद साइन करना ज़रूरी है (गाइड अंग्रेज़ी में)](../en/ios-install.md)।

## सोर्स कोड से बिल्ड करें

```sh
scripts/build-tsnet.sh                                    # Tailscale
host/android/gradlew -p host/android :app:assembleDebug   # Android Host
scripts/build-macos.sh                                    # macOS Controller
```

अन्य प्लेटफ़ॉर्म और टेस्ट के लिए [बिल्ड गाइड (अंग्रेज़ी में)](../en/build.md) देखें।

| डायरेक्टरी | सामग्री |
| --- | --- |
| `host/android/` | होस्ट ऐप, इंजन, वर्चुअल डेस्कटॉप और बिल्ट-इन Tailscale |
| `controller/web/` | सभी कंट्रोलर के लिए साझा कंट्रोल पेज |
| `controller/core/` | साझा Go कोर |
| `controller/*/` | हर प्लेटफ़ॉर्म का विंडो शेल |
| `design/` | लोगो और साझा स्टाइल |

## योगदान दें

Issues और pull requests का स्वागत है। शुरुआत से पहले [योगदान गाइड](../../CONTRIBUTING.md) पढ़ें। हर वर्शन के बदलावों के लिए [बदलावों की सूची (अंग्रेज़ी में)](../en/CHANGELOG.md) देखें।

## लाइसेंस

[Apache-2.0](../../LICENSE) · [तृतीय-पक्ष सूचनाएँ](../../NOTICE)

Tailscale, Tailscale Inc. का ट्रेडमार्क है। इस प्रोजेक्ट का Tailscale Inc. से कोई संबंध नहीं है।
