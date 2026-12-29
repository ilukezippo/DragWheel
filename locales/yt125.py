"""1.2.6: YouTube's robot check."""
KEYS = ["Playing in your browser",
        "YouTube wants to check this connection isn't a robot, so this video plays in a small browser window on top. "
        "Floats play YouTube again when YouTube stops asking."]

T = {
    "ar": ["يعمل في متصفحك",
           "يوتيوب يريد التأكد أن هذا الاتصال ليس روبوتاً، لذلك يعمل هذا الفيديو في نافذة متصفح صغيرة فوق النوافذ. "
           "ستعمل روابط يوتيوب في Float من جديد عندما يتوقف يوتيوب عن الطلب."],
    "fr": ["Lecture dans votre navigateur",
           "YouTube veut vérifier que cette connexion n'est pas un robot : la vidéo est lue dans une petite fenêtre "
           "de navigateur au premier plan. Les Floats liront à nouveau YouTube quand YouTube ne le demandera plus."],
    "es": ["Se reproduce en tu navegador",
           "YouTube quiere comprobar que esta conexión no es un robot, así que el vídeo se reproduce en una pequeña "
           "ventana del navegador siempre visible. Los Float volverán a reproducir YouTube cuando deje de pedirlo."],
    "tr": ["Tarayıcınızda oynatılıyor",
           "YouTube bu bağlantının robot olmadığını doğrulamak istiyor; video üstte duran küçük bir tarayıcı "
           "penceresinde oynatılıyor. YouTube sormayı bırakınca Float'lar YouTube'u yeniden oynatır."],
    "de": ["Wird im Browser abgespielt",
           "YouTube will prüfen, dass diese Verbindung kein Roboter ist, daher läuft das Video in einem kleinen "
           "Browserfenster im Vordergrund. Floats spielen YouTube wieder ab, sobald YouTube nicht mehr fragt."],
    "ru": ["Воспроизводится в браузере",
           "YouTube хочет убедиться, что это подключение не робот, поэтому видео идёт в маленьком окне браузера "
           "поверх остальных. Float снова будет играть YouTube, когда YouTube перестанет спрашивать."],
    "zh": ["在浏览器中播放",
           "YouTube 想确认此连接不是机器人，所以这个视频在一个置顶的小浏览器窗口中播放。YouTube 不再要求后，浮窗会恢复播放 YouTube。"],
    "ja": ["ブラウザーで再生中",
           "YouTube がこの接続がロボットでないか確認しようとしているため、この動画は最前面の小さなブラウザー画面で再生されます。"
           "YouTube の確認がなくなれば、フロートで再び YouTube を再生できます。"],
    "pt": ["Reproduzindo no navegador",
           "O YouTube quer verificar que esta conexão não é um robô, então o vídeo toca numa pequena janela do "
           "navegador sempre à frente. Os Floats voltam a tocar YouTube quando o YouTube parar de pedir."],
    "it": ["In riproduzione nel browser",
           "YouTube vuole verificare che questa connessione non sia un robot, quindi il video viene riprodotto in una "
           "piccola finestra del browser in primo piano. I Float riprodurranno di nuovo YouTube quando smetterà di chiederlo."],
    "hi": ["आपके ब्राउज़र में चल रहा है",
           "YouTube जाँचना चाहता है कि यह कनेक्शन रोबोट नहीं है, इसलिए यह वीडियो ऊपर रहने वाली छोटी ब्राउज़र विंडो में चलता है। "
           "YouTube के पूछना बंद करने पर Float फिर से YouTube चलाएँगे।"],
    "fa": ["در مرورگر شما پخش می‌شود",
           "یوتیوب می‌خواهد مطمئن شود این اتصال ربات نیست، پس این ویدیو در یک پنجرهٔ کوچک مرورگر روی همه پخش می‌شود. "
           "وقتی یوتیوب دیگر نپرسد، Floatها دوباره یوتیوب را پخش می‌کنند."],
    "ur": ["آپ کے براؤزر میں چل رہا ہے",
           "یوٹیوب تصدیق کرنا چاہتا ہے کہ یہ کنکشن روبوٹ نہیں، اس لیے یہ ویڈیو اوپر رہنے والی چھوٹی براؤزر ونڈو میں چلتی ہے۔ "
           "یوٹیوب کے پوچھنا بند کرنے پر Float دوبارہ یوٹیوب چلائیں گے۔"],
}
