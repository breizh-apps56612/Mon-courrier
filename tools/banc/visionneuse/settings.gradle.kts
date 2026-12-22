// Visionneuse du banc : petite appli de test qui reçoit les fichiers ouverts par l'appli testée
// et vérifie qu'ils sont lisibles (taille, signature PDF/PNG/JPEG/ZIP…). Projet Gradle indépendant.
pluginManagement {
    repositories {
        google()
        mavenCentral()
        gradlePluginPortal()
    }
}
dependencyResolutionManagement {
    repositories {
        google()
        mavenCentral()
    }
}
rootProject.name = "banc-visionneuse"
