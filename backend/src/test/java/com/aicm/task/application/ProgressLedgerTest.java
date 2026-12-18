package com.aicm.task.application;

import java.math.BigDecimal;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class ProgressLedgerTest {
    @Test void autoProgressRequiresAllSteps() {
        assertEquals(0,new ProgressLedger.Counts(0,0).percent());
        assertEquals(33,new ProgressLedger.Counts(3,1).percent());
        assertEquals(99,new ProgressLedger.Counts(201,200).percent());
        assertEquals(100,new ProgressLedger.Counts(3,3).percent());
    }
    @Test void rejectsPartialSimpleAndNonIntegralPercentages() {
        assertThrows(TaskException.class,()->ProgressLedger.validate("SIMPLE",75));
        assertThrows(TaskException.class,()->ProgressLedger.validate("OTHER",0));
        for(String n:new String[]{"-1","100.1","0.01","1e20"})
            assertThrows(TaskException.class,()->ProgressLedger.integer(new BigDecimal(n)));
        assertEquals(100,ProgressLedger.integer(new BigDecimal("100.0")));
        ProgressLedger.validate("SIMPLE",0);
        ProgressLedger.validate("SIMPLE",100);
    }
}
