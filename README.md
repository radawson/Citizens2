Citizens2 README
================

Citizens is an NPC plugin for Paper. It was first released on March 5, 2011, and has since seen numerous updates. Citizens provides an API which developers can use to create their own NPC characters. More information on the API can be found on the API page of the Citizens Wiki (https://wiki.citizensnpcs.co/API).

This fork builds a Paper-only plugin for Minecraft 26.3 and 26.4. Compile and test with Java 25:

```
./gradlew build
```

The shaded plugin jar is written to `build/libs/`.

NPC data is stored in SQLite by default (`plugins/Citizens/citizens.db`). Set `storage.type` to `yaml` to keep `saves.yml`, or `mysql` / `mariadb` for a shared SQL server. SQL tables use the prefix `storage.table-prefix` (default `citizens_`). MySQL TLS defaults to `storage.mysql.ssl: preferred`. If the SQL database is empty and `saves.yml` exists, Citizens imports it once and leaves the original file in place.

Compatible with:
* Paper 26.3 and 26.4
* CitizensAPI (for compiling purposes only)

Extra information
=================

Javadoc: http://jd.citizensnpcs.co

Developmental builds: https://ci.citizensnpcs.co/job/Citizens2/

For questions/help join our discord at: https://discord.gg/Q6pZGSR
