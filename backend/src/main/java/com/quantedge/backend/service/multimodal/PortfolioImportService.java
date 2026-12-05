package com.quantedge.backend.service.multimodal;

import java.io.IOException;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import java.util.regex.Pattern;

import com.quantedge.backend.dto.response.CandleResponse;
import com.quantedge.backend.dto.response.PortfolioImportResponse;
import com.quantedge.backend.dto.response.PortfolioImportResponse.HoldingStatus;
import com.quantedge.backend.dto.response.PortfolioImportResponse.ImportedHolding;
import com.quantedge.backend.dto.response.StockDetailResponse;
import com.quantedge.backend.entity.Attachment;
import com.quantedge.backend.entity.Company;
import com.quantedge.backend.entity.User;
import com.quantedge.backend.enums.AttachmentKind;
import com.quantedge.backend.exception.InvalidAttachmentException;
import com.quantedge.backend.repository.CompanyRepository;
import com.quantedge.backend.service.StockDetailService;
import com.quantedge.backend.service.agent.AgentRunContext;
import com.quantedge.backend.service.agent.specialist.ExtractedHoldings;
import com.quantedge.backend.service.agent.specialist.PortfolioExtractorAgent;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.web.multipart.MultipartFile;

/**
 * Turns a holdings screenshot from another broker into a reviewable list. The Portfolio Extractor
 * (vision) reads the rows; each row is then checked deterministically against QuantEdge's own
 * data: the ticker must exist in the companies table, and an average cost must sit inside the
 * stock's 52-week range. Vision models misread digits, so anything unconfirmed is flagged for the
 * user rather than trusted. Nothing here places or stages an order.
 */
@Slf4j
@Service
public class PortfolioImportService {

    /** Rows checked per screenshot; each one may cost a price-history lookup. */
    static final int MAX_ROWS = 15;

    private static final Pattern TICKER = Pattern.compile("[A-Z][A-Z.\\-]{0,9}");

    private final AttachmentService attachmentService;
    private final PortfolioExtractorAgent portfolioExtractorAgent;
    private final CompanyRepository companyRepository;
    private final StockDetailService stockDetailService;

    public PortfolioImportService(
            AttachmentService attachmentService,
            PortfolioExtractorAgent portfolioExtractorAgent,
            CompanyRepository companyRepository,
            StockDetailService stockDetailService) {
        this.attachmentService = attachmentService;
        this.portfolioExtractorAgent = portfolioExtractorAgent;
        this.companyRepository = companyRepository;
        this.stockDetailService = stockDetailService;
    }

    public PortfolioImportResponse importScreenshot(User user, MultipartFile file) {
        attachmentService.requireAvailable();
        if (file == null || file.isEmpty()) {
            throw new InvalidAttachmentException("No file was uploaded.");
        }
        byte[] bytes;
        try {
            bytes = file.getBytes();
        } catch (IOException e) {
            throw new InvalidAttachmentException("The upload could not be read.");
        }
        Attachment attachment =
                attachmentService.store(user, bytes, file.getOriginalFilename(), AttachmentKind.PORTFOLIO_SCREENSHOT);

        // One extraction call plus one corrective retry, with the specialist reserve on top.
        AgentRunContext ctx = AgentRunContext.standalone(user, List.of(attachment), 3);
        ExtractedHoldings extracted = portfolioExtractorAgent.extract(ctx, attachment);

        List<ImportedHolding> holdings =
                extracted.rows().stream().limit(MAX_ROWS).map(this::check).toList();
        return new PortfolioImportResponse(attachment.getId(), extracted.currency(), extracted.confidence(), holdings);
    }

    ImportedHolding check(ExtractedHoldings.Row row) {
        List<String> notes = new ArrayList<>();
        Optional<Company> company = resolve(row);
        if (company.isEmpty()) {
            notes.add("No QuantEdge company matches \"" + (row.symbol() != null ? row.symbol() : row.rawName())
                    + "\"; pick the ticker yourself.");
        }
        if (row.quantity() == null || row.quantity() <= 0) {
            notes.add("Quantity could not be read.");
        }
        if (row.avgCost() != null && row.avgCost() <= 0) {
            notes.add("Average cost " + row.avgCost() + " is not a valid price.");
        } else if (row.avgCost() != null && company.isPresent()) {
            checkAgainstYearRange(company.get().getSymbol(), row.avgCost(), notes);
        }

        return new ImportedHolding(
                row.rawName(),
                company.map(Company::getSymbol).orElse(null),
                company.map(Company::getName).orElse(null),
                row.quantity(),
                row.avgCost(),
                notes.isEmpty() ? HoldingStatus.CONFIRMED : HoldingStatus.NEEDS_REVIEW,
                notes);
    }

    private Optional<Company> resolve(ExtractedHoldings.Row row) {
        for (String candidate : new String[] {row.symbol(), row.rawName()}) {
            if (candidate == null) {
                continue;
            }
            String ticker = candidate.trim().toUpperCase(Locale.ROOT);
            if (TICKER.matcher(ticker).matches()) {
                Optional<Company> company = companyRepository.findBySymbol(ticker);
                if (company.isPresent()) {
                    return company;
                }
            }
        }
        return Optional.empty();
    }

    /** Flags an average cost outside the last 52 weekly candles' low-high range. */
    private void checkAgainstYearRange(String symbol, double avgCost, List<String> notes) {
        try {
            List<CandleResponse> candles = stockDetailService
                    .getStockDetail(symbol, "1week", 52)
                    .map(StockDetailResponse::candles)
                    .orElse(List.of());
            if (candles == null || candles.isEmpty()) {
                notes.add("No price history to check the average cost against.");
                return;
            }
            double low = candles.stream().mapToDouble(CandleResponse::low).min().orElseThrow();
            double high =
                    candles.stream().mapToDouble(CandleResponse::high).max().orElseThrow();
            if (avgCost < low || avgCost > high) {
                notes.add(String.format(
                        Locale.ROOT,
                        "Average cost %.2f is outside %s's 52-week range %.2f-%.2f: check for a misread "
                                + "digit, or a position bought more than a year ago.",
                        avgCost,
                        symbol,
                        low,
                        high));
            }
        } catch (RuntimeException e) {
            log.warn("Could not check the average cost for {}: {}", symbol, e.getMessage());
            notes.add("Price history was unavailable, so the average cost was not checked.");
        }
    }
}
