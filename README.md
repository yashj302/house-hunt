# House Hunt

House Hunt is a private Android tracker for apartments and houses you are considering. Listings stay on the phone. Nothing is uploaded.

Android 8.0 (API 26) or newer.

Add a building name, description, rent, and a phone number or email. Attach two photos, and drop a location pin from GPS or typed coordinates. Mark a place as shortlisted, contacted, and visited. Search, sort by rent, and compare rents. Export a zip backup and import it later.

Currency defaults to AED. Change it on a listing if the rent is in another currency. Uninstalling the app deletes the listings, so export a backup first if you want to keep them.

## Build

Open this folder in Android Studio and run the `app` configuration. Android Studio uses its own JDK.

From a terminal, point `JAVA_HOME` at JDK 17, then:

```
gradlew.bat :app:assembleDebug
```

`local.properties` is machine-specific and is not in git. Android Studio writes it when you open the project.
