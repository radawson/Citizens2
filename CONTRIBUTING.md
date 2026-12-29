Citizens welcomes contributors and pull requests. Feel free to join the [Discord](https://discord.gg/Q6pZGSR) for tips and tricks when writing your first pull request.

Before you get started, bear in mind that we do require a Contributor's License Agreement (CLA) to prevent licensing issues in the future.
Sign the CLA [here](https://cla-assistant.io/CitizensDev/Citizens2)

Development environment setup
=============================
1. Clone this repository.
2. Install Java 25. The Gradle wrapper downloads the matching toolchain when needed.
3. Import the Gradle project in your IDE of choice.

Citizens is structured as a Gradle multi-project build:
`main` - the main Citizens codebase, compiled against Paper API
`v26_3_R1` - Paper 26.3 internals, compiled with paperweight-userdev and Mojang mappings
`v26_4_R1` - Paper 26.4 internals, compiled with paperweight-userdev and Mojang mappings

The root project shades `main` and both version modules into one plugin jar.

4. Build and test with:

```
./gradlew build
```

The shaded jar is written to `build/libs/`.

Now you're ready to start creating a pull request!

Creating a pull request
=======================
1. Pull request your changes to the relevant Citizens repo using Github's pull request feature
2. Sign the CLA and make sure you own the rights to all of your contributions
3. Include JavaDocs for your code that other people might use, such as API methods
4. There are no specific style requirements at present
