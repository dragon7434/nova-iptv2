# NOVA HD Player (Android TV + Mobile)

## APK ਬਣਾਓ (ਫ਼ੋਨ ਤੋਂ ਵੀ)
1. github.com ਉੱਤੇ **Private** repository ਬਣਾਓ (project ਵਿੱਚ signing key ਹੈ)।
2. **Add file → Upload files** ਤੋਂ `NOVA-Player.zip` ਉਸੇ ਤਰ੍ਹਾਂ (ਬਿਨਾਂ Extract ਕੀਤੇ) Upload ਕਰਕੇ Commit ਕਰੋ।
3. **Add file → Create new file**; ਨਾਮ ਵਿੱਚ `.github/workflows/build.yml` ਲਿਖੋ, `build.yml` ਦਾ ਸਾਰਾ text paste ਕਰਕੇ Commit ਕਰੋ।
4. **Actions** tab ਖੋਲ੍ਹੋ। Build ਹਰਾ ਹੋਣ ਉੱਤੇ, ਹੇਠਾਂ **Artifacts → NOVA-Player-APK** download ਕਰੋ।
5. Download ਹੋਈ ZIP ਨੂੰ Extract ਕਰੋ; ਅੰਦਰ `app-debug.apk` ਹੈ।

ਫ਼ੋਨ ਉੱਤੇ ਬਟਨ ਨਾ ਦਿਸੇ ਤਾਂ browser ਵਿੱਚ "Desktop site" ਚਾਲੂ ਕਰੋ।

## Install
- **Mobile:** APK ਖੋਲ੍ਹੋ ਅਤੇ "Install unknown apps" ਦੀ ਇਜਾਜ਼ਤ ਦਿਓ।
- **TV:** APK ਨੂੰ USB drive ਜਾਂ "Send files to TV" app ਨਾਲ TV ਉੱਤੇ ਭੇਜੋ, ਫਿਰ file manager ਤੋਂ ਖੋਲ੍ਹੋ।
- Android 6 ਜਾਂ ਨਵਾਂ ਚਾਹੀਦਾ ਹੈ।

## ਵਰਤੋਂ
- **Add account:** Xtream login (server, username, password) ਜਾਂ M3U link।
- ਐਪ ਵਿੱਚ ਕੋਈ channel ਸ਼ਾਮਲ ਨਹੀਂ; ਆਪਣਾ account ਜਾਂ playlist ਪਾਓ।
- **TV remote:** arrows ਨਾਲ ਚੁਣੋ, OK ਨਾਲ ਖੋਲ੍ਹੋ। Player ਵਿੱਚ OK = controls, Up/Down ਜਾਂ CH+/CH- = channel ਬਦਲੋ।
- **Mobile:** Live TV ਵਿੱਚ ਉੱਪਰ/ਹੇਠਾਂ swipe = channel ਬਦਲੋ।

## ਧਿਆਨ ਦਿਓ
- Password ਅਤੇ link ਫ਼ੋਨ/TV ਉੱਤੇ encrypt ਹੋ ਕੇ save ਹੁੰਦੇ ਹਨ। ਪਰ `http://` server ਨੂੰ ਭੇਜਣ ਵੇਲੇ encrypt ਨਹੀਂ ਹੁੰਦੇ; `https://` ਹੋਵੇ ਤਾਂ ਉਹੀ ਵਰਤੋ।
- Movies tab ਸਿਰਫ਼ Xtream account ਵਿੱਚ ਹੈ। Series ਅਤੇ TV guide (EPG) ਇਸ version ਵਿੱਚ ਨਹੀਂ ਹਨ।
