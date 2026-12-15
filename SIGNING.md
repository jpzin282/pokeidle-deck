# Assinatura permanente dos APKs

O workflow nunca deve usar a debug keystore temporária do GitHub Actions para assinar um APK Release. Sem uma chave estável configurada, ele gera somente um APK Release **sem assinatura**, identificado como `pokeidle-deck-release-unsigned`.

## Configurar uma chave estável para builds futuros

1. Gere uma keystore privada fora do repositório e guarde uma cópia de segurança em local seguro. Exemplo:

   ```bash
   keytool -genkeypair -v -keystore pokeidle-release.jks -alias pokeidle-release -keyalg RSA -keysize 3072 -validity 10000
   ```

2. Converta a keystore para Base64 localmente:

   ```bash
   base64 -w 0 pokeidle-release.jks
   ```

3. Em GitHub → Settings → Secrets and variables → Actions, crie estes quatro *repository secrets*:

   - `POKEIDLE_RELEASE_KEYSTORE_BASE64`: conteúdo Base64 da keystore.
   - `POKEIDLE_RELEASE_STORE_PASSWORD`: senha da keystore.
   - `POKEIDLE_RELEASE_KEY_ALIAS`: alias criado no keytool.
   - `POKEIDLE_RELEASE_KEY_PASSWORD`: senha da chave.

4. O workflow valida que os quatro secrets estão presentes. Com todos configurados, o artifact `pokeidle-deck-release` será assinado com essa chave estável. Sem nenhum deles, somente o Release sem assinatura será gerado. Uma configuração parcial interrompe o build para evitar um APK assinado incorretamente.

## Limitação da instalação 0.4.0 atual

Uma chave nova e estável **não recupera** a chave privada que assinou o APK 0.4.0 já instalado. O Android aceita atualização no mesmo applicationId somente quando o certificado de assinatura corresponde ao instalado ou existe uma linhagem válida de rotação de chave. Como a chave privada antiga não foi preservada, não é possível criar essa linhagem agora.

Portanto, mantenha o aplicativo atual instalado. Não use um APK Release novo para tentar atualizá-lo e não desinstale o 0.4.0 para testar. A primeira instalação que usar a nova chave ainda exige uma estratégia de migração de dados/sessões aprovada e testada.
