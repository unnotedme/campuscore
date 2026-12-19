package com.campuscore.reporting;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;

class CsvTest {
    @Test
    void quotesAndEscapes() {
        assertThat(ReportingService.csv("plain")).isEqualTo("plain");
        assertThat(ReportingService.csv("a,b")).isEqualTo("\"a,b\"");
        assertThat(ReportingService.csv("say \"hi\"")).isEqualTo("\"say \"\"hi\"\"\"");
        assertThat(ReportingService.csv(null)).isEmpty();
    }

    @Test
    void neutralisesSpreadsheetFormulas() {
        assertThat(ReportingService.csv("=HYPERLINK(\"x\")")).startsWith("\"'=");
        assertThat(ReportingService.csv(-3)).isEqualTo("-3");   // real numbers are left alone
    }
}
