package com.quantedge.backend.enums;

/**
 * What an uploaded attachment is, which decides the specialist agent that reads it: chart images go
 * to the chart vision agent, documents to the document analyst, and broker screenshots to the
 * portfolio extractor.
 */
public enum AttachmentKind {
    CHART_IMAGE,
    DOCUMENT,
    PORTFOLIO_SCREENSHOT
}
