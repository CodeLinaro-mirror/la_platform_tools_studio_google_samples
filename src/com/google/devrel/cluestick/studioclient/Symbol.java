/*
 * Copyright (C) 2016 The Android Open Source Project
 *
 * Licensed under the Apache License, Version 2.0 (the "License");
 * you may not use this file except in compliance with the License.
 * You may obtain a copy of the License at
 *
 *      http://www.apache.org/licenses/LICENSE-2.0
 *
 * Unless required by applicable law or agreed to in writing, software
 * distributed under the License is distributed on an "AS IS" BASIS,
 * WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
 * See the License for the specific language governing permissions and
 * limitations under the License.
 */
package com.google.devrel.cluestick.studioclient;

import java.util.regex.Pattern;

/**
 * Entity class that represents a Java symbol.
 */
public class Symbol {

  // Java packages consist of several segments broken by a period. Each segment must not be empty,
  // must not start with a digit, and must otherwise only contain [a-z0-9_].
  //   Vaguely inferred from: https://docs.oracle.com/javase/tutorial/java/package/namingpkgs.html
  private static final Pattern PACKAGE_PATTERN = Pattern.compile("^([a-z_][a-z0-9_]*\\.)*");

  /** E.g. java.util.ArrayList */
  public final String qualifiedName;

  /** E.g. java.util */
  public final String packageName;

  /** E.g. ArrayList */
  public final String symbolName;

  public Symbol(String qualifiedName) {
    this.qualifiedName = qualifiedName;

    // Assume from the first occurrence of a character not included as package name characters,
    // class name starts.
    String[] splits = PACKAGE_PATTERN.split(qualifiedName);
    if (splits.length > 1) {
      this.symbolName = splits[1];
      int packageLength = qualifiedName.length() - this.symbolName.length() - 1;
      this.packageName = qualifiedName.substring(0, packageLength);
    } else {
      this.packageName = "";
      this.symbolName = qualifiedName;
    }
  }

  /**
   * @return Whether this {@link Symbol} is qualified.
   */
  public boolean isQualified() {
    return !packageName.isEmpty();
  }

  @Override
  public String toString() {
    return String.format("{Symbol: %s, Package: %s}", symbolName, packageName);
  }
}
