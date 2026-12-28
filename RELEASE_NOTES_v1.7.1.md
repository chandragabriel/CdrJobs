# CdrJobs 1.7.1 — Cadera Connect

Requires the CdrJobs endpoint and database migration in [Cadera #62](https://github.com/chandragabriel/cadera/pull/62). Deploy those first.

1. Keep a backup of the existing plugin folder. Replace the JAR while the server is stopped. Vault and PlaceholderAPI remain optional.
2. Run `/cdrjobsadmin activate` as admin or console. Enter the private code on https://cadera.site/dashboard within 15 minutes. Repeat the command to display the current code.
3. Jobs, SQLite, hooks and the public API start only after verification. Keep the activation directory private and preserve it across updates. Never copy it to another server.
4. On restart online verification is required. During operation the grant is refreshed every 15 minutes. Rejection stops the plugin. During temporary network failures it retries within the current signed grant, never beyond expiry. Restart after resolving connectivity or unlinking.

Build with Java 21 and Maven: `mvn clean verify`.
