package com.yunect.devflow.code.internal;
import java.util.*;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;
class GitLabReferenceParserTest {
 @Test void readsTypedCodesNextToChineseWithoutAcceptingPartialIdentifiers(){var result=GitLabReferenceParser.parseCodes("修复BUG-123登录问题，关联REQ-001需求；验证CASE-100000测试用例。忽略abcBUG-456、abc#BUG-457、BUG-458abc、BUG-459_foo、pre-BUG-460");assertEquals(List.of(new GitLabReferenceParser.Code("BUG",123),new GitLabReferenceParser.Code("REQ",1),new GitLabReferenceParser.Code("CASE",100000)),result.ids());}
 @Test void parsesTypedBusinessReferencesAndRejectsAmbiguousNumbers(){var result=GitLabReferenceParser.parseCodes("fix: #bug-00123 TASK-123456 REQ-00001 CASE-1234567 DESIGN-00023 #123 bug-0 abcBUG-5 BUG-00123");assertEquals(List.of(new GitLabReferenceParser.Code("BUG",123),new GitLabReferenceParser.Code("TASK",123456),new GitLabReferenceParser.Code("REQ",1),new GitLabReferenceParser.Code("CASE",1234567),new GitLabReferenceParser.Code("DESIGN",23)),result.ids());}
 @Test void recognizesShortNumbersWithoutMatchingUuidPrefixesOrPartialIdentifiers(){var result=GitLabReferenceParser.parseNumbers("fix: #1234 #5678 #1234 #012 abc#22 #12abc #9999999999999999999 #12345678-90ab-cdef-1234-567890abcdef");assertEquals(List.of(1234L,5678L),result.ids());assertFalse(result.truncated());}
 @Test void recognizesOnlyCompleteExplicitUuidReferencesAndDeduplicates(){var id=UUID.fromString("01234567-89ab-cdef-0123-456789abcdef");var other=UUID.fromString("12345678-90ab-cdef-1234-567890abcdef");var result=GitLabReferenceParser.parse("修复 #"+id+"，关联 #"+id+" and #"+other+"；忽略 #123 和 abc#"+other+"x");assertEquals(List.of(id,other),result.ids());assertFalse(result.truncated());}
 @Test void marksExcessReferencesInsteadOfSilentlyTreatingThemAsComplete(){var text=new StringBuilder();for(int i=0;i<55;i++)text.append("#").append(UUID.randomUUID()).append(' ');var result=GitLabReferenceParser.parse(text.toString());assertEquals(50,result.ids().size());assertTrue(result.truncated());}
}
