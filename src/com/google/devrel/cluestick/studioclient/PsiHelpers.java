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

import com.intellij.psi.PsiArrayType;
import com.intellij.psi.PsiClass;
import com.intellij.psi.PsiClassType;
import com.intellij.psi.PsiElement;
import com.intellij.psi.PsiFile;
import com.intellij.psi.PsiInvalidElementAccessException;
import com.intellij.psi.PsiMember;
import com.intellij.psi.PsiMethod;
import com.intellij.psi.PsiModifier;
import com.intellij.psi.PsiType;
import com.intellij.psi.PsiTypeElement;
import com.intellij.psi.PsiVariable;
import com.intellij.psi.util.MethodSignatureBackedByPsiMethod;

import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.List;

/**
 * Utility methods for working with Psi* objects from IntelliJ.
 */
class PsiHelpers {

  private PsiHelpers() {
  }

  /**
   * Finds symbol names from internal classes, based on the given target element.
   *
   * The most relevant symbols are returned earlier in the {@link Collection}.
   *
   * @param targetElement To examine for symbols.
   * @return Names of identified symbols.
   */
  @NotNull
  public static Collection<Symbol> findSymbols(@Nullable PsiElement targetElement) {
    if (targetElement == null) {
      return Collections.emptyList();
    }
    Helper helper = new Helper(targetElement);
    return helper.symbols;
  }

  /**
   * Finds the nearest {@link PsiClass}, by superclass, that is in an internal/binary class file.
   *
   * @param c The class to search from.
   * @return The nearest binary class, ignoring {@code Object}, possibly {@code null}.
   */
  @Nullable
  public static PsiClass nearestBinaryClass(@Nullable PsiClass c) {
    while (c != null) {
      if (classIsObject(c)) {
        break;
      } else if (elementInBinaryClass(c)) {
        return c;
      }
      c = c.getSuperClass();
    }
    return null;
  }

  /**
   * Returns whether the passed class is {@code Object}.
   *
   * @param c The class to check,
   * @return Whether this is "java.lang.Object".
   */
  public static boolean classIsObject(@Nullable PsiClass c) {
    // TODO: actually compare to java.lang.Object?
    return c.getSuperClass() == null;
  }

  /**
   * Returns whether the target element is internal, aka in a binary class file. Uses various
   * checks to confirm this, including file type, file not writable, or just prefix matching.
   *
   * @param targetElement The target element to check.
   * @return Whether this target element is located in a binary class file.
   */
  public static boolean elementInBinaryClass(@Nullable PsiElement targetElement) {
    if (targetElement == null) {
      return false;
    }
    targetElement = targetElement.getOriginalElement();
    PsiFile file = null;
    try {
      file = targetElement.getContainingFile();
    } catch (PsiInvalidElementAccessException e) {
      // fine, ignore
    }

    // If the element comes from a binary file, assume it's indexable.
    if (file != null && file.getFileType().isBinary()) {
      return true;
    }

    // Assume that unwriteable code is internal (e.g., loaded Android source files).
    if (!targetElement.isWritable()) {
      return true;
    }

    // Use a lazy fallback if all else fails - check for "java." or "android." prefixes.
    PsiClass relatedClass = classForElement(targetElement);
    if (relatedClass != null) {
      String name = relatedClass.getQualifiedName();
      if (name != null) {
        boolean isInternal = name.startsWith("java.") || name.startsWith("android.");
        if (isInternal) {
          return true;
        }
      }
    }

    return false;
  }

  /**
   * Returns the closely related {@link PsiClass} for this {@link PsiElement}, if possible.
   *
   * This returns itself or the owning class.
   *
   * @param element The element to examine.
   * @return The closely related {@link PsiClass}.
   */
  @Nullable
  public static PsiClass classForElement(@Nullable PsiElement element) {
    if (element instanceof PsiClass) {
      return (PsiClass) element;
    }
    if (element instanceof PsiMember) {
      return ((PsiMember) element).getContainingClass();
    }
    if (element instanceof PsiVariable) {
      // falls through to next if block
      element = ((PsiVariable) element).getTypeElement();
    }
    if (element instanceof PsiTypeElement) {
      PsiType type = ((PsiTypeElement) element).getType();
      if (type instanceof PsiArrayType) {
        type = ((PsiArrayType) type).getComponentType();
      }
      if (type instanceof PsiClassType) {
        return ((PsiClassType) type).resolve();
      }
    }
    return null;
  }

  /**
   * Helper is a private static helper class to generate symbol names from a {@link PsiElement}.
   *
   * Yields symbols from the constructor, so this class is single-use.
   */
  private static class Helper {
    final List<Symbol> symbols = new ArrayList<Symbol>();

    Helper(@NotNull PsiElement targetElement) {

      // PsiMember is a member, e.g., a field (enum/variable) or method, on a class.
      if (targetElement instanceof PsiMember) {
        this.yield((PsiMember) targetElement);
      }

      // PsiMethod is a method on a class. Find all the methods it overrides, regardless of how
      // far away they were defined (e.g., will match onCreate from numerous superclasses).
      if (targetElement instanceof PsiMethod) {
        // TODO(thorogood): Is this returned in a sane order (closest first)?
        List<PsiMethod> queue = new ArrayList<PsiMethod>();
        queue.add((PsiMethod) targetElement);

        for (int i = 0; i < queue.size(); ++i) {
          PsiMethod method = queue.get(i);
          if (i > 0 && !this.yield(method)) {  // don't yield first method, done as PsiMember above
            continue;
          }
          List<MethodSignatureBackedByPsiMethod> supers =
              method.findSuperMethodSignaturesIncludingStatic(false);
          for (MethodSignatureBackedByPsiMethod sig : supers) {
            queue.add(sig.getMethod());
          }
        }
      }

      // PsiVariable is a variable (including a PsiField, which is yielded above). Examine its type.
      if (targetElement instanceof PsiVariable) {
        targetElement = ((PsiVariable) targetElement).getTypeElement();
      }

      // PsiTypeElement is a literal use of e.g., GoogleMap in code, as a return type or other type.
      // It's not a class definition itself - that's PsiClass, below.
      if (targetElement instanceof PsiTypeElement) {
        PsiType type = ((PsiTypeElement) targetElement).getType();
        if (type instanceof PsiArrayType) {
          type = ((PsiArrayType) type).getComponentType();
        }
        if (type instanceof PsiClassType) {
          targetElement = ((PsiClassType) type).resolve();
        } else {
          this.yield(type.getCanonicalText());  // probably int, float etc
        }
      }

      // PsiClass is the definition of a class, e.g. "public class Foo {", or an anonymous class.
      // This is the last block, so try to aggressively match the class related to this element.
      PsiClass targetClass = null;
      if (targetElement instanceof PsiClass) {
        targetClass = (PsiClass) targetElement;
      } else if (symbols.isEmpty()) {
        // no other symbols found, try to find something
        targetClass = classForElement(targetElement);
      }
      if (targetClass != null) {
        PsiClass current = targetClass;

        // Yield all binary super classes, in order closest -> farthest. This will yield e.g.,
        // MainActivity to [Activity,Context].
        while ((current = nearestBinaryClass(current)) != null) {
          this.yield(current);
          current = current.getSuperClass();
        }

        // Yield only directly implemented interfaces.
        PsiClass interfaces[] = targetClass.getInterfaces();
        for (PsiClass i : interfaces) {
          this.yield(i);
        }
      }
    }

    /**
     * @param s String symbol to yield, if non-empty.
     * @return Whether the symbol was yielded.
     */
    private boolean yield(@Nullable String s) {
      if (s != null && !s.isEmpty()) {
        symbols.add(new Symbol(s));
        return true;
      }
      return false;
    }

    /**
     * @param c Class to yield, if non-null and with a qualified name.
     * @return Whether the class was yielded.
     */
    private boolean yield(@Nullable PsiClass c) {
      if (elementInBinaryClass(c)) {
        return this.yield(c.getQualifiedName());
      }
      return false;
    }

    /**
     * @param m Member to yield, including an unqualified name.
     * @return Whether the member was yielded.
     */
    private boolean yield(@Nullable PsiMember m) {
      if (m.hasModifierProperty(PsiModifier.PRIVATE)) {
        return false;
      }
      PsiClass containingClass = m.getContainingClass();
      String classPrefix = "";
      if (elementInBinaryClass(containingClass)) {
        String qualifiedName = containingClass.getQualifiedName();
        if (qualifiedName != null) {
          classPrefix = String.format("%s.", qualifiedName);
        }
      }
      return this.yield(String.format("%s%s", classPrefix, m.getName()));
    }
  }
}
