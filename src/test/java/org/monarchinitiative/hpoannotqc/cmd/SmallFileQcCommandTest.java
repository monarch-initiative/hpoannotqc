package org.monarchinitiative.hpoannotqc.cmd;

import ch.qos.logback.classic.Level;
import ch.qos.logback.classic.Logger;
import ch.qos.logback.classic.spi.ILoggingEvent;
import ch.qos.logback.core.read.ListAppender;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.slf4j.LoggerFactory;
import picocli.CommandLine;

import java.io.File;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.stream.Collectors;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class SmallFileQcCommandTest {

    private static final String HEADER = "#diseaseID\tdiseaseName\tphenotypeID\tphenotypeName\tonsetID\tonsetName\t" +
            "frequency\tsex\tnegation\tmodifier\tdescription\tpublication\tevidence\tbiocuration";

    private static void writeSmallFile(Path dir, String omimId, String hpoId) throws IOException {
        String row = String.format("OMIM:%s\tTest disease\t%s\tTest phenotype\t\t\t\t\t\t\t\tOMIM:%s\tIEA\tHPO:iea[2009-02-17]",
                omimId, hpoId, omimId);
        Files.writeString(dir.resolve("OMIM-" + omimId + ".tab"), HEADER + "\n" + row + "\n");
    }

    /**
     * An invalid line in one file must not stop the QC: every file with errors is reported, and the exit code is 1.
     */
    @Test
    void testReportsInvalidLinesInAllFiles(@TempDir Path dir) throws IOException {
        // HP:9999999 is not in the test ontology
        writeSmallFile(dir, "100001", "HP:9999999");
        writeSmallFile(dir, "100002", "HP:9999999");
        String hpJson = new File(SmallFileQcCommandTest.class.getClassLoader().getResource("hp.json").getFile())
                .getAbsolutePath();

        Logger logger = (Logger) LoggerFactory.getLogger(SmallFileQcCommand.class);
        ListAppender<ILoggingEvent> appender = new ListAppender<>();
        appender.start();
        logger.addAppender(appender);
        int exitCode;
        try {
            exitCode = new CommandLine(new SmallFileQcCommand())
                    .execute("--annot", dir.toString(), "--hpo", hpJson);
        } finally {
            logger.detachAppender(appender);
        }

        List<String> errors = appender.list.stream()
                .filter(e -> e.getLevel() == Level.ERROR)
                .map(ILoggingEvent::getFormattedMessage)
                .collect(Collectors.toList());
        assertEquals(1, exitCode);
        assertTrue(errors.stream().anyMatch(m -> m.contains("OMIM-100001.tab")), errors.toString());
        assertTrue(errors.stream().anyMatch(m -> m.contains("OMIM-100002.tab")), errors.toString());
    }
}
