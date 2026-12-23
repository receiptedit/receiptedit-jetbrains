package com.receiptedit.jetbrains.ide;

import com.intellij.credentialStore.CredentialAttributes;
import com.intellij.credentialStore.CredentialAttributesKt;
import com.intellij.ide.passwordSafe.PasswordSafe;
import org.jetbrains.annotations.Nullable;

/**
 * The free ReceiptEdit API key, kept in the IDE password safe (system keychain or KeePass),
 * never in settings files. Reading can be slow, so call it off the UI thread.
 *
 * Written in Java so it calls the one-argument CredentialAttributes constructor, which is not deprecated
 * in any supported IDE version (Kotlin would pick the default-arguments constructor instead).
 */
public final class ApiKeyStore {
    private ApiKeyStore() {
    }

    private static CredentialAttributes attributes() {
        return new CredentialAttributes(CredentialAttributesKt.generateServiceName("ReceiptEdit", "API key"));
    }

    public static @Nullable String get() {
        String key = PasswordSafe.getInstance().getPassword(attributes());
        if (key == null) return null;
        key = key.trim();
        return key.isEmpty() ? null : key;
    }

    public static void set(@Nullable String key) {
        String value = key == null ? null : key.trim();
        PasswordSafe.getInstance().setPassword(attributes(), value == null || value.isEmpty() ? null : value);
    }
}
