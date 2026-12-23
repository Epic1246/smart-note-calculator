# Smart Note Calculator — Yapay Zeka Ajanı Geliştirme Kılavuzu (`AGENTS.md`)

Bu doküman, **`Epic1246/smart-note-calculator`** (`com.notecalculator`) projesinde çalışan yapay zeka ajanları için temel derleme ve geliştirme kurallarını tanımlar. Mimari, tasarım sistemi ve sürüm detayları için [docs/ARCHITECTURE.md](docs/ARCHITECTURE.md), [docs/DESIGN_SYSTEM.md](docs/DESIGN_SYSTEM.md), [docs/RELEASE_BUILD.md](docs/RELEASE_BUILD.md) ve [CONTRIBUTING.md](CONTRIBUTING.md) dosyalarına başvurun.

## Temel Kurallar

1. **Gradle Önbelleği & Temiz Derleme Kuralı:**
   - Android derlemelerinde hız için Gradle önbelleği (cache) aktif kullanılır; ancak final release paketlerinde veya önbellek kaynaklı tutarsızlık şüphesinde `./gradlew clean` ile temiz derleme alınır.
2. **%100 Çevrimdışı Gizlilik & Sıfır İzin:**
   - Ağ izni (`INTERNET`), analitik, telemetri, reklam veya üçüncü parti izleme SDK'ları kesinlikle eklenmez.
3. **120Hz Akıcılık & Test Kapsamı:**
   - `DrawScope` / `Canvas` içinde kare başı nesne üretiminden ve gereksiz Compose yeniden çizimlerinden kaçının; `domain/math/` ve `domain/categorizer/` değişikliklerini `./gradlew :app:testDebugUnitTest` ile doğrulayın.
4. **R8 Full Mode & Kalıcı Release İmzalama:**
   - `android.enableR8.fullMode=true` ayarını ve [`.github/workflows/r8-release.yml`](.github/workflows/r8-release.yml) içindeki test, R8 `mapping.txt` doğrulama ve kalıcı keystore kontrollerini koruyun.
5. **Revyl Otomatik APK Yükleme Kuralı:**
   - Smart Note Calculator Revyl Android App ID `86a44375-8334-48ce-8190-3644e05749a5` olup [`.github/workflows/r8-release.yml`](.github/workflows/r8-release.yml) içindeki Revyl CLI kurulumu ve APK yükleme adımları kesinlikle silinmemelidir.

