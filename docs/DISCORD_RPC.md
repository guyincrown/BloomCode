# Discord Rich Presence — status

Rich Presence is **not implemented** in this source snapshot.

The supplied `discord_partner_sdk.aar` was inspected as an archive. It includes Java classes under `com.discord.socialsdk`, native libraries for armeabi-v7a, arm64-v8a, x86 and x86_64, and Prefab headers. The Java wrapper surface includes connect/sendFrame/disconnect-style transport methods. Presence payload semantics, initialization, lifecycle and callbacks must be integrated against the SDK's supported documentation and validated with the Discord Android client.

The supplied AAR contains no license file or redistribution terms. It is intentionally not copied into the distributable app. Confirm SDK terms before bundling or redistributing it.

## Future asset setup
Upload the actual images from `https://github.com/guyincrown/BloomCodeassets` to the Discord Developer Portal's Rich Presence Art Assets. Suggested keys (subject to exact portal upload names): `bloomcode`, `html`, `typescript`, `javascript`, `python`, `java`, `cpp`, `c`, `kotlin`. Discord receives keys, never raw GitHub URLs. The app must not send filenames, project names or secrets when privacy settings disallow them.

No Discord application ID is hard-coded because the app currently sends no presence.
