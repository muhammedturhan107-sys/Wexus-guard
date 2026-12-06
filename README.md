# WEXUS-GUARD

Paper 1.21.11 plugin for monitoring Java heap usage and warning server operators.

## Build

GitHub Actions builds the plugin with Java 21 and Maven. Download the `WEXUS-GUARD-JAR` artifact from the Actions run.

## Command

- `/wexusram` — displays current Java heap usage.

## Notes

This plugin monitors the JVM heap and sends warnings at the configured thresholds. It cannot increase physical RAM or guarantee that the server will never run out of memory.
