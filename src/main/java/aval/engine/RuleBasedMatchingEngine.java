//Dev: Rayyan
//Use Cases: UC6 fallback
package aval.engine;

import aval.common.enums.MatchType;
import aval.domain.ai.MatchHypothesis;
import aval.domain.ai.StandardizedTransaction;
import aval.domain.core.MatchingConfig;
import java.math.BigDecimal;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

//@desc:   Deterministic engine that uses hard-coded business rules (Exact Amount, Date Proximity) to find matches.
//@grasp:  Concrete Strategy, High Cohesion
//@gof:    Strategy
public class RuleBasedMatchingEngine implements MatchingEngine {

    //-------------- Attributes ----------------------//
    private final MatchingConfig matchingConfig;
    private static final double EXACT_MATCH_CONFIDENCE = 1.0;

    public RuleBasedMatchingEngine(MatchingConfig matchingConfig) {
        this.matchingConfig = matchingConfig;
    }

    //-------------- Methods ----------------------//
    @Override
    public List<MatchHypothesis> generateHypotheses(
        List<StandardizedTransaction> ledgerTransactions,
        List<StandardizedTransaction> bankTransactions
    ) {
        List<MatchHypothesis> hypotheses = new ArrayList<>();
        int dateToleranceDays = matchingConfig.getRuleBasedDateToleranceDays();

        Map<BigDecimal, List<StandardizedTransaction>> bankByAmount = new HashMap<>();
        for (StandardizedTransaction bank : bankTransactions) {
            bankByAmount.computeIfAbsent(bank.getAmount().stripTrailingZeros(), amount -> new ArrayList<>())
                .add(bank);
        }

        for (StandardizedTransaction ledger : ledgerTransactions) {
            List<StandardizedTransaction> sameAmount = bankByAmount.getOrDefault(
                ledger.getAmount().stripTrailingZeros(), List.of()
            );
            for (StandardizedTransaction bank : sameAmount) {
                long daysBetween = Math.abs(ChronoUnit.DAYS.between(ledger.getValueDate(), bank.getValueDate()));
                if (daysBetween <= dateToleranceDays) {
                    MatchHypothesis hypothesis = new MatchHypothesis(
                        ledger, bank, EXACT_MATCH_CONFIDENCE, MatchType.EXACT_RULE
                    );
                    hypothesis.setJustification(
                        "Exact amount match within " + dateToleranceDays + "-day tolerance window."
                    );
                    hypotheses.add(hypothesis);
                }
            }
        }

        return hypotheses;
    }

}
