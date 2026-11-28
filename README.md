# AndebolCast (Android)

Aplicação AndebolCast empacotada com Capacitor.

## Criar o APK
Cada envio para o ramo `main` compila o APK automaticamente (separador **Actions**).
Também pode arrancar manualmente: **Actions → Criar APK → Run workflow**.

O APK fica em **Releases** (`AndebolCast.apk`).

## Onde ficam os ficheiros
- Vídeos e destaques: `Filmes/AndebolCast` (Android 10 ou superior)
- Lista de equipas exportada: `Transferências/AndebolCast`

## Pastas
- `web/` a aplicação
- `native/` código Android, ícones e chave de assinatura
- `scripts/` preparação da compilação

**Mantenha este repositório privado:** `native/debug.keystore` é a chave que assina o APK.
