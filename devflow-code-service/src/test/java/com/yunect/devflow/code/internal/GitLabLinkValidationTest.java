package com.yunect.devflow.code.internal;

import java.net.URI;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class GitLabLinkValidationTest {
 @Test void validatesRecognizedGitLabCommitAgainstRepositoryAndRevision() {
  var sha="a".repeat(40);
  var link=URI.create("https://git.example:8443/group/sub/repo/-/commit/"+sha);
  assertDoesNotThrow(()->CodeReferenceService.validateGitLabLink(URI.create("https://git.example:8443/group/sub/repo.git/"),link,sha));
  assertThrows(IllegalArgumentException.class,()->CodeReferenceService.validateGitLabLink(URI.create("https://git.example:8443/group/other"),link,sha));
  assertThrows(IllegalArgumentException.class,()->CodeReferenceService.validateGitLabLink(URI.create("https://git.example:8443/group/sub/repo"),link,"b".repeat(40)));
  assertDoesNotThrow(()->CodeReferenceService.validateGitLabLink(URI.create("https://git.example:8443/group/repo"),URI.create("https://git.example:8443/custom/commit"),sha));
 }
}
