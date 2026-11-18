package com.yunect.devflow.security.api;

import org.junit.jupiter.api.Test;
import org.yunect.foundation.kernel.security.PrincipalContext;

import static org.assertj.core.api.Assertions.assertThat;

class SubjectRefFoundationContractTest {

    @Test
    void exposesDevFlowSubjectThroughBusinessNeutralFoundationContract() {
        PrincipalContext principal = new SubjectRef(
                "https://identity.internal",
                "user-1001",
                true);

        assertThat(principal.id()).isEqualTo("https://identity.internal|user-1001");
        assertThat(principal.authorities()).isEmpty();
        assertThat(principal.attributes())
                .containsEntry("issuer", "https://identity.internal")
                .containsEntry("subject", "user-1001")
                .containsEntry("active", true);
    }
}
