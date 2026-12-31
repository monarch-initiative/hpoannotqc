package org.monarchinitiative.hpoannotqc.cmd;

import org.monarchinitiative.phenol.annotations.formats.hpo.HpoAssociationData;
import org.monarchinitiative.phenol.annotations.formats.hpo.HpoGeneAnnotation;
import org.monarchinitiative.phenol.annotations.io.hpo.*;
import org.monarchinitiative.phenol.base.PhenolRuntimeException;
import org.monarchinitiative.phenol.io.OntologyLoader;
import org.monarchinitiative.phenol.ontology.data.Ontology;
import org.monarchinitiative.phenol.ontology.data.TermId;
import picocli.CommandLine;


import java.io.BufferedWriter;
import java.io.File;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.util.*;
import java.util.concurrent.Callable;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Function;
import java.util.function.Predicate;
import java.util.stream.Collectors;

/**
 * Command for generating supplemental files for downstream consumers.
 *
 * <p>This command creates supplemental data files that provide different views
 * of the HPO annotation data for various use cases:</p>
 * <ul>
 *   <li><b>genes_to_phenotype.txt</b>: Maps genes to their associated phenotypes</li>
 *   <li><b>phenotype_to_genes.txt</b>: Maps phenotypes to their associated genes</li>
 *   <li><b>genes_to_disease.txt</b>: Maps genes to their associated diseases</li>
 * </ul>
 *
 * <p>These files are generated from the main phenotype.hpoa file and Orphanet
 * gene-disease mappings, providing convenient access patterns for different
 * analysis workflows.</p>
 *
 * @author <a href="mailto:peter.robinson@jax.org">Peter Robinson</a>
 * @author <a href="mailto:michael.gargano@jax.org">Michael Gargano</a>
 */
@CommandLine.Command(name = "supplemental-files", mixinStandardHelpOptions = true, description = "Create g2p, p2g, g2d files")
public class SupplementalFilesCommand implements Callable<Integer> {
    /**
     * Directory with hp.json and en_product6.xml files.
     */
    @CommandLine.Option(names = {"-d", "--data"},
            description = "directory of hpo data (default: ${DEFAULT-VALUE})")
    private String dataDirectory = ".";
    @CommandLine.Option(names = {"-o", "--output"},
            description = "path to output dir (default: ${DEFAULT-VALUE})")
    private String outputDirectory = ".";

    Map<TermId, Map<TermId, HpoAnnotationLine>> phenotypeToDisease;
    Map<TermId, List<HpoGeneAnnotation>> phenotypeToGene;

    Map<TermId, Collection<TermId>> geneIdsToDisease;

    Map<TermId, Map<TermId, Collection<TermId>>> annotationCache = new HashMap<>();

    /**
     * Default constructor for SupplementalFilesCommand.
     */
    public SupplementalFilesCommand() {
    }


    @Override
    public Integer call() throws IOException {
        final File hpJson = new File(String.format("%s%s%s", dataDirectory, File.separator, "hp.json"));
        final Path orphaToGenePath = Path.of(String.format("%s%s%s", dataDirectory, File.separator, "en_product6.xml"));
        final Path omimToGene = Path.of(String.format("%s%s%s", dataDirectory, File.separator, "mim2gene_medgen"));
        final Path hgncPath = Path.of(String.format("%s%s%s", dataDirectory, File.separator, "hgnc_complete_set.txt"));
        final Path hpoAssociations = Path.of(String.format("%s%s%s", dataDirectory, File.separator, "phenotype.hpoa"));
        final String geneToPhenotypeFileName = "genes_to_phenotype.txt";
        final String outputFileGeneToPhenotype = String.format("%s%s%s", outputDirectory, File.separator, geneToPhenotypeFileName);
        final String phenotypeToGeneFileName = "phenotype_to_genes.txt";
        final String outputFilePhenotypeToGene = String.format("%s%s%s", outputDirectory, File.separator, phenotypeToGeneFileName);
        final String geneToDiseaseFileName = "genes_to_disease.txt";
        final String outputFileGeneToDisease = String.format("%s%s%s", outputDirectory, File.separator, geneToDiseaseFileName);
        if (!hpJson.exists()) {
            throw new RuntimeException("Could not find hp.json at " + hpJson);
        }
        Ontology hpoOntology = OntologyLoader.loadOntology(hpJson);
        Set<DiseaseDatabase> diseaseDatabases = Set.of(DiseaseDatabase.OMIM, DiseaseDatabase.ORPHANET);
        HpoaDiseaseDataContainer diseases = HpoaDiseaseDataLoader.of(diseaseDatabases).loadDiseaseData(hpoAssociations);
        HpoAssociationData hpoAssocationData = HpoAssociationData.builder(hpoOntology).orphaToGenePath(orphaToGenePath)
        .hpoDiseases(diseases).mim2GeneMedgen(omimToGene).hgncCompleteSetArchive(hgncPath).build();

        this.phenotypeToGene = hpoAssocationData.hpoToGeneAnnotations().stream().collect(Collectors.groupingBy(HpoGeneAnnotation::id));
        this.phenotypeToDisease = generatePhenotypeToDisease(diseases);
        this.geneIdsToDisease = hpoAssocationData.associations().geneIdToDiseaseIds();

        // phenotype -> gene, inherits down al the childrens genes
        try (BufferedWriter writer = Files.newBufferedWriter(Path.of(outputFilePhenotypeToGene), StandardOpenOption.CREATE)){
            writer.write(String.join("\t", "hpo_id", "hpo_name", "ncbi_gene_id", "gene_symbol", "disease_id"));
            writer.newLine();
            hpoOntology.getTerms().stream().distinct().forEach(term -> {
                final TermId phenotype = term.id();
                Collection<TermId> children = hpoOntology.graph().extendWithDescendants(phenotype, true);
                final Optional<String> phenotypeLabel = hpoOntology.getTermLabel(phenotype);
                if(phenotypeLabel.isEmpty()) {
                    throw new RuntimeException(String.format("Can not find label for phenotype id %s.", phenotype));
                }
                // Get all the children genes and unique them
                // Filter out genes with no symbol
                List<HpoGeneAnnotation> annotations = children.stream()
                        .flatMap(termId -> phenotypeToGene.getOrDefault(termId, Collections.emptyList()).stream())
                        .filter(distinctByKey(HpoGeneAnnotation::getEntrezGeneId))
                        .filter(g -> !g.getEntrezGeneSymbol().equals("-"))
                        .sorted(Comparator.comparing(HpoGeneAnnotation::id)).collect(Collectors.toList());
                for (HpoGeneAnnotation annotation: annotations) {

                    try {
                        for (TermId diseaseId: intersecting_annotations(annotation.id(), annotation.getItemId())) {
                            writer.write(String.join("\t",
                                    phenotype.toString(),
                                    phenotypeLabel.get(),
                                    String.valueOf(annotation.getEntrezGeneId()),
                                    annotation.getEntrezGeneSymbol(),
                                    diseaseId.toString()
                            ));
                            writer.newLine();
                        }
                    } catch (IOException e) {
                        throw new PhenolRuntimeException(e);
                    }
                }
            });
            writer.flush();
        }
        // Gene -> Phenotype no inheritance
        try (BufferedWriter writer = Files.newBufferedWriter(Path.of(outputFileGeneToPhenotype), StandardOpenOption.CREATE)){
            writer.write(String.join("\t",  "ncbi_gene_id", "gene_symbol", "hpo_id", "hpo_name", "frequency", "disease_id"));
            writer.newLine();
            hpoAssocationData.hpoToGeneAnnotations().stream().sorted(Comparator.comparing(HpoGeneAnnotation::getEntrezGeneId))
                    .forEach(annotation -> {
                        Collection<TermId> intersecting_diseases = intersecting_annotations(annotation.id(), annotation.getItemId());
                        for (TermId disease: intersecting_diseases
                             ) {
                            String frequency = "-";
                            HpoAnnotationLine line = this.phenotypeToDisease.getOrDefault(annotation.id(), Collections.emptyMap()).get(disease);
                            if(line != null && !line.frequency().isBlank()){
                                frequency = line.frequency();
                            }
                            try {
                                writer.write(String.join("\t",
                                        String.valueOf(annotation.getEntrezGeneId()),
                                        annotation.getEntrezGeneSymbol(),
                                        annotation.id().toString(),
                                        annotation.getTermName(),
                                        frequency,
                                        disease.toString()

                                ));
                                writer.newLine();
                            } catch (IOException e) {
                                throw new PhenolRuntimeException(e);
                            }
                        }
                    });
            writer.flush();
        }
        try (BufferedWriter writer = Files.newBufferedWriter(Path.of(outputFileGeneToDisease), StandardOpenOption.CREATE)){
            writer.write(String.join("\t",  "ncbi_gene_id", "gene_symbol", "association_type", "disease_id", "source"));
            writer.newLine();
            hpoAssocationData.associations().diseaseToGeneAssociations().forEach(diseaseAssocation -> {
                    String source;
                    if(diseaseAssocation.diseaseId().getPrefix().contains("OMIM")){
                        source = "ftp://ftp.ncbi.nlm.nih.gov/gene/DATA/mim2gene_medgen";
                    } else if(diseaseAssocation.diseaseId().getPrefix().contains("ORPHA")){
                        source = "http://www.orphadata.org/data/xml/en_product6.xml";
                    } else {
                        source = "";
                    }
                diseaseAssocation.associations().forEach(diseaseGene -> {
                        try {
                            writer.write(String.join("\t",
                                    diseaseGene.geneIdentifier().id().toString(),
                                    diseaseGene.geneIdentifier().symbol(),
                                    diseaseGene.associationType().toString(),
                                    diseaseAssocation.diseaseId().getValue(),
                                    source
                            ));
                            writer.newLine();
                        } catch (IOException e) {
                            throw new PhenolRuntimeException(e);
                        }
                    });
            });
            writer.flush();
        }
        return 0;
    }

    public static <T> Predicate<T> distinctByKey(Function<? super T, ?> keyExtractor) {

        Map<Object, Boolean> seen = new ConcurrentHashMap<>();
        return t -> seen.putIfAbsent(keyExtractor.apply(t), Boolean.TRUE) == null;
    }

    Collection<TermId> intersecting_annotations(TermId phenotype_id, TermId gene_id) {
        if(phenotype_id == null || gene_id == null){
            return Collections.emptyList();
        }
        // Diseases with this phenotype
        final Collection<TermId> diseasePhenotypeAnnotations = this.phenotypeToDisease.getOrDefault(phenotype_id, Collections.emptyMap()).keySet();
        // Diseases with this gene
        final Collection<TermId> diseaseGeneAnnotations = this.geneIdsToDisease.getOrDefault(gene_id, Collections.emptyList());
        Map<TermId, Collection<TermId>> phenotypeToAnnotation = annotationCache.get(phenotype_id);
        if(phenotypeToAnnotation != null && phenotypeToAnnotation.containsKey(gene_id)){
            return annotationCache.get(phenotype_id).get(gene_id);
        } else {
            Collection<TermId> intersecting = diseasePhenotypeAnnotations.stream().filter(diseaseGeneAnnotations::contains).collect(Collectors.toList());
            Map<TermId, Collection<TermId>> map = new HashMap<>();
            map.putIfAbsent(gene_id, intersecting);
            this.annotationCache.putIfAbsent(phenotype_id, map);
            return intersecting;
        }
    }

     Map<TermId, Map<TermId, HpoAnnotationLine>> generatePhenotypeToDisease(HpoaDiseaseDataContainer diseaseData) {
        Map<TermId, Map<TermId, HpoAnnotationLine>> phenotypeToDisease = new HashMap<>();
        diseaseData.stream().forEach(disease -> disease.annotationLines().forEach(phenotype -> {
            // A negated (NOT) line means that the disease does not have the phenotype
            if (phenotype.isNegated()) {
                return;
            }
            TermId hpoId = phenotype.id();
            phenotypeToDisease.computeIfAbsent(hpoId, (k) -> new HashMap<>()).put(disease.id(), phenotype);
        }));
        return phenotypeToDisease;
    }

}
