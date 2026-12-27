# Supabase cloud backup for Elvano Admin HP

## One-time Supabase setup

1. Open the Supabase SQL Editor for the Elvano project.
2. Run `schema-cloud-backup.sql` from this directory.
3. In Authentication → Providers, enable Email sign-in.
4. Keep the Storage bucket `elvano-backups` private. The SQL script creates it as private and applies owner-folder policies.
5. In Project Settings → API Keys, use only the Publishable key in the Android app. Never use a Secret/service_role key in Android, Gradle, source control, or a client-side workflow.

## Android local configuration

Add these lines to the developer's untracked `local.properties` file at the repository root:

```properties
SUPABASE_URL=https://qxopfbcsudexodlrkzco.supabase.co
SUPABASE_PUBLISHABLE_KEY=sb_publishable_REPLACE_WITH_PROJECT_PUBLISHABLE_KEY
```

Alternatively pass Gradle project properties in CI:
`-PSUPABASE_URL=https://qxopfbcsudexodlrkzco.supabase.co -PSUPABASE_PUBLISHABLE_KEY=$SUPABASE_PUBLISHABLE_KEY`.

Do not commit `local.properties`, passwords, access/refresh tokens, or any Supabase Secret key. The app stores the Auth access/refresh tokens in AndroidX EncryptedSharedPreferences. The cashier PIN remains local and is not used as cloud identity.

## Backup behavior and scope

- Manual backup/restore is available from Admin HP → Pengaturan → Backup & Pemulihan Cloud.
- If signed in, an automatic backup is queued after cashier login and after a transaction is recorded (5-second debounce).
- Backup includes transaction history, hourly rates, saved display messages, and branding assets.
- Backup excludes cashier PIN, TV pairing credentials, local IP/port, terminal snapshots/tombstones, and active billing sessions.
- Restore requires explicit confirmation, verifies compressed size and SHA-256, checks schema version, and merges transaction rows in a SQLite transaction using the unique `session_id` to avoid duplicates. It never reactivates old billing sessions.
- Each user's manifest rows and Storage objects are protected by RLS and a UUID first-folder segment. The app uses the public publishable key only.

This first release uses backup schema version 1. Test with a non-production Supabase account and a disposable Android install before relying on it as the only recovery path.
