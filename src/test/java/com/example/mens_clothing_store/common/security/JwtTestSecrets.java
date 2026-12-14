package com.example.mens_clothing_store.common.security;

/**
 * Test-only JWT secrets. Never use these values outside tests.
 */
public final class JwtTestSecrets {

    public static final String SECRET =
            "dGVzdC1vbmx5LWp3dC1zZWNyZXQtaHMyNTYtMDEyMzQ1Njc4OWFiY2RlZi0wMDAx";

    public static final String OTHER_SECRET =
            "b3RoZXItdGVzdC1vbmx5LWp3dC1zZWNyZXQtaHMyNTYtMDEyMzQ1Njc4OWFiY2RlZg==";

    public static final String SECRET_PROPERTY = "security.jwt.secret=" + SECRET;

    public static final String EXPIRATION_PROPERTY = "security.jwt.expiration=PT1H";

    private JwtTestSecrets() {
    }
}
