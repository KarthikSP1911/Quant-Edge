package com.quantedge.backend.service.multimodal;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import java.util.stream.IntStream;

import com.quantedge.backend.dto.response.CandleResponse;
import com.quantedge.backend.dto.response.PortfolioImportResponse;
import com.quantedge.backend.dto.response.PortfolioImportResponse.HoldingStatus;
import com.quantedge.backend.dto.response.PortfolioImportResponse.ImportedHolding;
import com.quantedge.backend.dto.response.StockDetailResponse;
import com.quantedge.backend.entity.Attachment;
import com.quantedge.backend.entity.Company;
import com.quantedge.backend.entity.User;
import com.quantedge.backend.enums.AttachmentKind;
import com.quantedge.backend.exception.MultimodalUnavailableException;
import com.quantedge.backend.repository.CompanyRepository;
import com.quantedge.backend.service.StockDetailService;
import com.quantedge.backend.service.agent.specialist.ExtractedHoldings;
import com.quantedge.backend.service.agent.specialist.ExtractedHoldings.Row;
import com.quantedge.backend.service.agent.specialist.PortfolioExtractorAgent;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.Mockito;
import org.springframework.mock.web.MockMultipartFile;

/**
 * Broker screenshot import: what the vision specialist read is only trusted once QuantEdge's own
 * data backs it up (known ticker, readable quantity, average cost inside the 52-week range).
 */
class PortfolioImportServiceTest {

    private AttachmentService attachmentService;
    private PortfolioExtractorAgent extractor;
    private CompanyRepository companyRepository;
    private StockDetailService stockDetailService;
    private PortfolioImportService service;
    private User user;
    private Attachment screenshot;
    private MockMultipartFile upload;

    @BeforeEach
    void setUp() {
        attachmentService = mock(AttachmentService.class);
        extractor = mock(PortfolioExtractorAgent.class);
        companyRepository = mock(CompanyRepository.class);
        stockDetailService = mock(StockDetailService.class);
        service = new PortfolioImportService(attachmentService, extractor, companyRepository, stockDetailService);
        user = User.builder().id(UUID.randomUUID()).build();
        screenshot = Attachment.builder()
                .id(UUID.randomUUID())
                .user(user)
                .kind(AttachmentKind.PORTFOLIO_SCREENSHOT)
                .mimeType("image/png")
                .sha256("x")
                .build();
        upload = new MockMultipartFile("file", "holdings.png", "image/png", TestMedia.image("png", 64, 32));
        when(attachmentService.store(eq(user), any(), eq("holdings.png"), eq(AttachmentKind.PORTFOLIO_SCREENSHOT)))
                .thenReturn(screenshot);
        when(companyRepository.findBySymbol(anyString())).thenReturn(Optional.empty());
        company("AAPL", "Apple Inc.", 150, 200);
    }

    private void company(String symbol, String name, double low, double high) {
        when(companyRepository.findBySymbol(symbol))
                .thenReturn(
                        Optional.of(Company.builder().symbol(symbol).name(name).build()));
        List<CandleResponse> candles = List.of(
                new CandleResponse("2026-01-02", low + 5, low + 10, low, low + 8, 1000),
                new CandleResponse("2026-06-01", high - 5, high, high - 10, high - 2, 1000));
        when(stockDetailService.getStockDetail(symbol, "1week", 52))
                .thenReturn(Optional.of(new StockDetailResponse(null, null, candles)));
    }

    private PortfolioImportResponse importRows(Row... rows) {
        when(extractor.extract(any(), eq(screenshot))).thenReturn(new ExtractedHoldings(List.of(rows), "USD", 0.9));
        return service.importScreenshot(user, upload);
    }

    @Test
    void aKnownTickerWithAPlausibleCostIsConfirmed() {
        PortfolioImportResponse result = importRows(new Row("Apple", "aapl", 10.0, 182.5));

        ImportedHolding holding = result.holdings().get(0);
        assertThat(holding.status()).isEqualTo(HoldingStatus.CONFIRMED);
        assertThat(holding.symbol()).isEqualTo("AAPL");
        assertThat(holding.companyName()).isEqualTo("Apple Inc.");
        assertThat(holding.notes()).isEmpty();
        assertThat(result.attachmentId()).isEqualTo(screenshot.getId());
        assertThat(result.currency()).isEqualTo("USD");
    }

    @Test
    void theRawNameIsTriedAsATickerWhenNoSymbolWasRead() {
        ImportedHolding holding =
                importRows(new Row("AAPL", null, 5.0, null)).holdings().get(0);

        assertThat(holding.symbol()).isEqualTo("AAPL");
        assertThat(holding.status()).isEqualTo(HoldingStatus.CONFIRMED);
    }

    @Test
    void anUnknownCompanyNeedsReview() {
        ImportedHolding holding = importRows(new Row("Some Private Co", null, 5.0, 10.0))
                .holdings()
                .get(0);

        assertThat(holding.status()).isEqualTo(HoldingStatus.NEEDS_REVIEW);
        assertThat(holding.symbol()).isNull();
        assertThat(holding.notes()).anyMatch(n -> n.contains("pick the ticker"));
        verify(stockDetailService, never()).getStockDetail(eq("Some Private Co"), any(), Mockito.anyInt());
    }

    @Test
    void aCostOutsideThe52WeekRangeIsFlaggedAsAPossibleMisread() {
        // A vision model reading 182.50 as 1825.0 is exactly the error this catches.
        ImportedHolding holding =
                importRows(new Row("Apple", "AAPL", 10.0, 1825.0)).holdings().get(0);

        assertThat(holding.status()).isEqualTo(HoldingStatus.NEEDS_REVIEW);
        assertThat(holding.notes()).anyMatch(n -> n.contains("52-week range 150.00-200.00"));
    }

    @Test
    void aMissingQuantityNeedsReview() {
        ImportedHolding holding =
                importRows(new Row("Apple", "AAPL", null, 182.5)).holdings().get(0);

        assertThat(holding.status()).isEqualTo(HoldingStatus.NEEDS_REVIEW);
        assertThat(holding.notes()).contains("Quantity could not be read.");
    }

    @Test
    void unavailablePriceHistoryIsNotedRatherThanFailingTheImport() {
        when(stockDetailService.getStockDetail("AAPL", "1week", 52))
                .thenThrow(new IllegalStateException("rate limited"));

        ImportedHolding holding =
                importRows(new Row("Apple", "AAPL", 10.0, 182.5)).holdings().get(0);

        assertThat(holding.status()).isEqualTo(HoldingStatus.NEEDS_REVIEW);
        assertThat(holding.notes()).anyMatch(n -> n.contains("not checked"));
    }

    @Test
    void rowsAreCappedSoOneScreenshotCannotFanOutIntoUnboundedLookups() {
        List<Row> rows = new ArrayList<>();
        IntStream.range(0, 40).forEach(i -> rows.add(new Row("Apple", "AAPL", 1.0, 182.5)));

        PortfolioImportResponse result = importRows(rows.toArray(Row[]::new));

        assertThat(result.holdings()).hasSize(PortfolioImportService.MAX_ROWS);
    }

    @Test
    void refusedWhenMultimodalIsOff() {
        Mockito.doThrow(new MultimodalUnavailableException())
                .when(attachmentService)
                .requireAvailable();

        assertThatThrownBy(() -> service.importScreenshot(user, upload))
                .isInstanceOf(MultimodalUnavailableException.class);
        verify(extractor, never()).extract(any(), any());
    }
}
