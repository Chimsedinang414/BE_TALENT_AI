package com.searchjob.jobpostingservice;

import static org.junit.jupiter.api.Assertions.*;

import com.searchjob.jobpostingservice.infrastructure.search.JobSearchText;
import org.junit.jupiter.api.Test;

class JobSearchTextTests {
  @Test
  void foldsVietnameseIncludingDStrokeAndCombiningAccents() {
    assertEquals("lap trinh vien da nang", JobSearchText.fold("LẬP TRÌNH VIÊN Đà Nẵng"));
    assertEquals("da nang", JobSearchText.fold("Đa\u0300 Nă\u0303ng"));
    assertEquals("ky su du lieu", JobSearchText.fold("Kỹ sư dữ liệu"));
    assertEquals("ha noi", JobSearchText.fold("Hà Nội"));
  }

  @Test
  void keepsTechnicalNamesAndLiteralSearchCharacters() {
    assertEquals("c++ / c# / .net / 100% *?", JobSearchText.fold("C++ / C# / .NET / 100% *?"));
    assertEquals("javascript", JobSearchText.fold("JavaScript"));
    assertNull(JobSearchText.fold(null));
    assertEquals("", JobSearchText.fold(""));
  }
}
