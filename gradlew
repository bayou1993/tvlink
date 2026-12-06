#!/bin/sh
# TVLink build stub — uses the workspace JDK17 + cached Gradle 8.7 distribution
# (same pattern as niagara-launcher-clone). GRADLE_USER_HOME points at the
# shared .gradle-home cache so dependencies resolve offline where possible.
export JAVA_HOME="/srv/dsh/workspace/.toolchains/java"
export GRADLE_USER_HOME="/srv/dsh/workspace/.gradle-home"
exec "/srv/dsh/workspace/.gradle-home/wrapper/dists/gradle-8.7-bin/bhs2wmbdwecv87pi65oeuq5iu/gradle-8.7/bin/gradle" --project-dir "/srv/dsh/workspace/tvlink" --no-daemon "$@"