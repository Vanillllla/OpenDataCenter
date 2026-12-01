"""Compile and run the balance analysis with Java 8 and the project's Gson jar."""
import os
from pathlib import Path
import subprocess
import sys
import tempfile


ROOT = Path(__file__).resolve().parents[2]


def main():
    java_home = os.environ.get("JAVA_HOME")
    bin_dir = Path(java_home, "bin") if java_home else Path()
    javac = str(bin_dir / "javac") if java_home else "javac"
    java = str(bin_dir / "java") if java_home else "java"
    gson = os.environ.get("ODC_GSON_JAR")
    if not gson:
        cache = Path(os.environ.get("GRADLE_USER_HOME", Path.home() / ".gradle"))
        jars = cache.glob("caches/modules-2/files-2.1/com.google.code.gson/gson/2.8.0/*/gson-2.8.0.jar")
        gson = next(jars, None)
    if not gson:
        raise SystemExit("Set ODC_GSON_JAR to the project's Gson 2.8.0 jar.")
    with tempfile.TemporaryDirectory(prefix="odc-balance-") as classes:
        subprocess.run(
            [javac, "-source", "8", "-target", "8", "-encoding", "UTF-8", "-cp", str(gson),
             "-sourcepath", "src/main/java", "-d", classes, "tools/balance/BalanceAnalysis.java"],
            cwd=ROOT, check=True,
        )
        classpath = os.pathsep.join((classes, str(gson), "src/main/resources"))
        subprocess.run([java, "-cp", classpath, "odc.BalanceAnalysis", *sys.argv[1:]], cwd=ROOT, check=True)


if __name__ == "__main__":
    main()
