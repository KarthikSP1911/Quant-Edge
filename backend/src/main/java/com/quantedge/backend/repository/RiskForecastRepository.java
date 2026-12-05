package com.quantedge.backend.repository;

import java.time.LocalDate;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import com.quantedge.backend.entity.Company;
import com.quantedge.backend.entity.RiskForecast;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;

public interface RiskForecastRepository extends JpaRepository<RiskForecast, UUID> {

    Optional<RiskForecast> findByCompanyAndAsOfAndModelVersion(Company company, LocalDate asOf, String modelVersion);

    Optional<RiskForecast> findFirstByCompanyAndAsOfBeforeOrderByAsOfDesc(Company company, LocalDate asOf);

    Optional<RiskForecast> findFirstByCompany_SymbolOrderByAsOfDesc(String symbol);

    List<RiskForecast> findByCompany_SymbolAndAsOfGreaterThanEqualOrderByAsOfAsc(String symbol, LocalDate from);

    List<RiskForecast> findByCompanyAndRealizedVolIsNull(Company company);

    List<RiskForecast> findByRealizedVolIsNotNull();

    /** The newest forecast of every company that has one. */
    @Query("select r from RiskForecast r join fetch r.company c where r.asOf ="
            + " (select max(r2.asOf) from RiskForecast r2 where r2.company = r.company)")
    List<RiskForecast> findLatestPerCompany();
}
