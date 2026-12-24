package com.bloomcode.ide

import com.bloomcode.ide.data.EnvFile
import org.junit.Assert.assertEquals
import org.junit.Test

class EnvFileTest {
    @Test fun parsesQuotesCommentsAndExport() {
        val vars = EnvFile.toMap("# c\nexport A=1\nB=\"two words\" # note\nC='x#y'\nD=plain # note\nbad line\n")
        assertEquals(mapOf("A" to "1", "B" to "two words", "C" to "x#y", "D" to "plain"), vars)
    }

    @Test fun editKeepsOtherLines() {
        assertEquals("# keep\nA=2\n\nB=3\n", EnvFile.set("# keep\nA=1\n\nB=3\n", "A", "2"))
        assertEquals("# keep\nB=3\n", EnvFile.remove("# keep\nA=1\nB=3\n", "A"))
    }

    @Test fun valuesSurviveARoundTrip() {
        for (v in listOf("", "abc.DEF-1_2", "two words", "a#b", "it's", "say \"hi\"", "c:\\dir", "line1\nline2")) {
            assertEquals(v, EnvFile.toMap(EnvFile.set("X=old\n", "K", v))["K"])
        }
    }
}
