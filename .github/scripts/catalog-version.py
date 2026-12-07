"""Read a [versions] entry from a Gradle catalog supplied on stdin."""
import sys
import tomllib

print(tomllib.load(sys.stdin.buffer)["versions"][sys.argv[1]])
