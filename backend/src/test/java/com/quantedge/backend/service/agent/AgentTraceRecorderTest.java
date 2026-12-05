package com.quantedge.backend.service.agent;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;

class AgentTraceRecorderTest {

    @Test
    void unwrapsAToolResultThatIsAJsonString() {
        String serialized = "\"**What was retrieved**\\n\\n| Item | Value |\\n|---|---|\\n| Price | $345.87 |\"";

        assertThat(AgentTraceRecorder.preview(serialized))
                .isEqualTo("**What was retrieved**\n\n| Item | Value |\n|---|---|\n| Price | $345.87 |");
    }

    @Test
    void leavesJsonObjectsAndPlainTextAlone() {
        assertThat(AgentTraceRecorder.preview("{\"symbol\":\"AAPL\"}")).isEqualTo("{\"symbol\":\"AAPL\"}");
        assertThat(AgentTraceRecorder.preview("  plain text  ")).isEqualTo("plain text");
        assertThat(AgentTraceRecorder.preview("\"not valid json")).isEqualTo("\"not valid json");
        assertThat(AgentTraceRecorder.preview(null)).isEqualTo("null");
    }

    @Test
    void cutsLongTextAtALineBreakNearTheLimit() {
        String row = "| row | " + "x".repeat(40) + " |\n";
        String table = row.repeat(20);

        String preview = AgentTraceRecorder.preview(table);

        assertThat(preview).endsWith(" |" + " …");
        assertThat(preview.length()).isLessThanOrEqualTo(AgentTraceRecorder.TRACE_PREVIEW_CHARS + 2);
        assertThat(preview.split("\n")).allMatch(line -> line.endsWith("|") || line.endsWith("| …"));
    }

    @Test
    void cutsAtTheLimitWhenThereIsNoNearbyLineBreak() {
        String preview = AgentTraceRecorder.preview("y".repeat(1000));

        assertThat(preview).isEqualTo("y".repeat(AgentTraceRecorder.TRACE_PREVIEW_CHARS) + " …");
    }
}
