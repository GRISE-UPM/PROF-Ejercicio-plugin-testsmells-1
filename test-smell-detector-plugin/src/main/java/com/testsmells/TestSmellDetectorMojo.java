package com.testsmells;

import org.apache.maven.plugin.AbstractMojo;
import org.apache.maven.plugin.MojoExecutionException;
import org.apache.maven.plugins.annotations.LifecyclePhase;
import org.apache.maven.plugins.annotations.Mojo;
import org.apache.maven.plugins.annotations.Parameter;
import testsmell.TestFile;
import testsmell.TestSmellDetector;
import thresholds.DefaultThresholds;

import java.io.File;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.stream.Stream;

@Mojo(name = "detect", defaultPhase = LifecyclePhase.TEST)
public class TestSmellDetectorMojo extends AbstractMojo {

    @Parameter(defaultValue = "${project.basedir}", readonly = true)
    private File projectDirectory;

    @Parameter(defaultValue = "${project.build.testSourceDirectory}", readonly = true)
    private File testSourceDirectory;

    @Parameter(defaultValue = "${project.build.sourceDirectory}", readonly = true)
    private File mainSourceDirectory;

    @Parameter(property = "skipTests", defaultValue = "false")
    private boolean skipTests;

    public void execute() throws MojoExecutionException {
        if (skipTests) {
            getLog().info("Tests are skipped, skipping test smell detection");
            return;
        }

        getLog().info("===========================================");
        getLog().info("  TEST SMELL DETECTOR  ");
        getLog().info("===========================================");
        getLog().info("Project directory: " + projectDirectory);
        getLog().info("Test source directory: " + testSourceDirectory);
        getLog().info("Main source directory: " + mainSourceDirectory);

        if (!testSourceDirectory.exists()) {
            getLog().warn("Test directory does not exist: " + testSourceDirectory);
            return;
        }

        try {
            // Detectar test smells
            runDetection();

        } catch (Exception e) {
            throw new MojoExecutionException("Error running test smell detection", e);
        }
    }

    private void runDetection() throws IOException {
        getLog().info("Scanning for test files...");

        // Encontrar todos los archivos de test
        List<TestFile> testFiles = new ArrayList<>();
        findTestFiles(testSourceDirectory, testFiles);

        getLog().info("Found " + testFiles.size() + " test file(s)");

        if (testFiles.isEmpty()) {
            getLog().warn("No test files found!");
            return;
        }

        // Crear el detector con thresholds por defecto
        TestSmellDetector detector = new TestSmellDetector(new DefaultThresholds());

        // Detectar smells en cada archivo
        for (TestFile testFile : testFiles) {
            getLog().info("Analyzing: " + testFile.getTestFileName());

            if (testFile.getHasProductionFile()) {
                getLog().info("  Production file: " + testFile.getProductionFilePath());
            }

            try {
                testFile = detector.detectSmells(testFile);

                // Imprimir resultados brevemente
                printTestSmellResults(testFile);

            } catch (Exception e) {
                getLog().warn("Error analyzing " + testFile.getTestFileName() + ": " + e.getMessage());
            }
        }

        getLog().info("Test smell detection complete!");
    }

    private void findTestFiles(File directory, List<TestFile> testFiles) throws IOException {
        if (!directory.exists()) {
            return;
        }

        try (Stream<Path> paths = Files.walk(directory.toPath())) {
            paths.filter(Files::isRegularFile)
                 .filter(p -> p.toString().endsWith(".java"))
                 .filter(p -> p.getFileName().toString().endsWith("Test.java") ||
                             p.getFileName().toString().endsWith("Tests.java"))
                 .forEach(path -> {
                     String testFilePath = path.toString();
                     String testFileName = path.getFileName().toString();

                     // Buscar el archivo de producción correspondiente (SUT)
                     String productionFilePath = findProductionFile(testFileName, path);

                     TestFile testFile = new TestFile(
                         projectDirectory.getName(),
                         testFilePath,
                         productionFilePath
                     );

                     testFiles.add(testFile);
                 });
        }
    }

    private String findProductionFile(String testFileName, Path testFilePath) {
        // Eliminar "Test" o "Tests" del nombre del archivo
        String productionFileName = testFileName
            .replace("Test.java", ".java")
            .replace("Tests.java", ".java");

        // Si el nombre no cambió, no es un archivo de test válido
        if (productionFileName.equals(testFileName)) {
            return "";
        }

        // Obtener el path relativo del test desde el directorio de tests
        Path relativePath = testSourceDirectory.toPath().relativize(testFilePath.getParent());

        // Construir el path esperado en el directorio de código de producción
        Path expectedProductionPath = mainSourceDirectory.toPath()
            .resolve(relativePath)
            .resolve(productionFileName);

        // Verificar si existe el archivo
        if (Files.exists(expectedProductionPath)) {
            getLog().info("Found production file: " + expectedProductionPath.toString() +
                         " for test: " + testFileName);
            return expectedProductionPath.toString();
        } else {
            getLog().warn("Production file not found: " + expectedProductionPath.toString() +
                         " for test: " + testFileName);
            return "";
        }
    }

    private void printTestSmellResults(TestFile testFile) {
        if (testFile.getTestSmells() == null || testFile.getTestSmells().isEmpty()) {
            getLog().info("  No test smells detected");
            return;
        }

        getLog().info("  Test smells found:");
        testFile.getTestSmells().forEach(smell -> {
            if (smell.hasSmell()) {
                getLog().warn("    - " + smell.getSmellName());
            }
        });
    }
}