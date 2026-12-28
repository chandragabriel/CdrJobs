# CdrJobs 1.8.0 — Admin GUI

Requires the standalone Cadera Connect integration and deployment of Cadera #62. No AruAPI or new database migration for the GUI. Keep your existing SQLite files and activation folder.

Open /cdrjobsadmin or /cjobsadmin gui [player] as an admin after activation. Only visible online players are listed. Use left click. Existing commands and permissions remain available. Reports and operation results appear in chat.

- Browse 28 players per page. View all five professions, XP, level, mastery tier and global Fate Essence.
- Adjust levels, XP, mastery and essence. GUI caps are 1,000,000 XP per addition and 100,000 Essence. Level changes clear current XP.
- Reset trials, cooldowns, individual professions or all player progress. Force Rebirth. Review target and confirm before applying changes via GUI. Direct commands retain their original behavior.
- Inspect, export, diagnose, debug Hunter and Resonance, reload configuration. Admin GUI requests are logged with actor and target UUIDs.

Paper acceptance tests on a disposable database:
1. Check activation, restart, aliases, tab completion and permission denial.
2. Check pagination with 29 players, disconnect and rejoin during confirmation, and loss of admin permission.
3. Check drag, hotbar swap, shift click, repeated click and cancellation. No inventory items should transfer.
4. Apply XP once, verify changes in inspect, then restart. Verify global and per-job scope with two players. Test reset only on disposable data.
