// package shell;

import java.io.File;
import java.io.PrintStream;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Scanner;

class Job {
    int id;
    Process process;
    String command;

    Job(int id, Process process, String command) {
        this.id = id;
        this.process = process;
        this.command = command;
    }
}

public class Main {
    private static int getNextJobId() {
        int id = 1;
        while (true) {
            boolean taken = false;
            for (Job job : activeJobs) {
                if (job.id == id) {
                    taken = true;
                    break;
                }
            }
            if (!taken)
                return id;
            id++;
        }
    }

    // static boolean builtin=false;
    static boolean executable = false;
    static int jobCount = 1;
    static List<Job> activeJobs = new ArrayList<>();
    static Path currentDir = Paths.get(System.getProperty("user.dir")).toAbsolutePath();

    public static void main(String[] args) throws Exception {

        Scanner sc = new Scanner(System.in);
        PrintStream originalOut = System.out;
        PrintStream originalErr = System.err;

        while (true) {
            reapJobs();

            System.out.print("$ ");
            if (!sc.hasNextLine())
                break;
            String input = sc.nextLine();
            String[] words = parseArguments(input);

            boolean isBackground = words[words.length - 1].equals("&");
            if (isBackground) {
                words = Arrays.copyOfRange(words, 0, words.length - 1);
            }

            String outputFile = null;
            boolean isStderr = false;
            boolean append = false;
            int redirIdx = -1;
            for (int i = 0; i < words.length; i++) {
                String w = words[i];
                if (w.equals(">") || w.equals("1>") || w.equals("2>") || w.equals(">>") || w.equals("1>>")
                        || w.equals("2>>")) {
                    if (i + 1 < words.length) {
                        redirIdx = i;
                        outputFile = words[i + 1];
                        isStderr = w.startsWith("2"); // True for 2> and 2>>
                        append = w.contains(">>"); // True for >> and 2>>
                    }
                    break;
                }
            }

            if (redirIdx > 0) {
                words = Arrays.copyOfRange(words, 0, redirIdx);
            }

            if (outputFile != null) {
                File outFile = currentDir.resolve(outputFile).normalize().toFile();
                if (outFile.getParentFile() != null) {
                    outFile.getParentFile().mkdirs(); // Creates missing folders like /tmp/dog/
                }
                PrintStream fileStream = new PrintStream(new java.io.FileOutputStream(outFile, append));
                if (isStderr) {
                    System.setErr(new PrintStream(fileStream));
                } else {
                    System.setOut(new PrintStream(fileStream));
                }
            }
            // --- MULTI-COMMAND PIPELINE HANDLING ---
            if (input.contains("|")) {
                // Split the initial arguments array back into groups separated by "|"
                List<List<String>> pipelineStages = new ArrayList<>();
                List<String> currentStage = new ArrayList<>();
                for (String word : words) {
                    if (word.equals("|")) {
                        pipelineStages.add(currentStage);
                        currentStage = new ArrayList<>();
                    } else {
                        currentStage.add(word);
                    }
                }
                pipelineStages.add(currentStage);

                int stagesCount = pipelineStages.size();
                java.io.InputStream currentIn = System.in; 

                List<Thread> threads = new ArrayList<>();

                for (int i = 0; i < stagesCount; i++) {
                    String[] cmdArgs = pipelineStages.get(i).toArray(new String[0]);
                    boolean isLast = (i == stagesCount - 1);

                    java.io.InputStream stageIn = currentIn;
                    java.io.PipedOutputStream nextOut = isLast ? null : new java.io.PipedOutputStream();
                    if (!isLast) {
                        currentIn = new java.io.PipedInputStream(nextOut);
                    }

                    Thread t = new Thread(() -> {
                        try {
                            String cmd = cmdArgs[0];
                            if (cmd.equals("echo")) {
                                PrintStream ps = new PrintStream(nextOut != null ? nextOut : System.out);
                                ps.println(String.join(" ", Arrays.copyOfRange(cmdArgs, 1, cmdArgs.length)));
                                ps.flush();
                            } else if (cmd.equals("type")) {
                                Scanner pipeScan = new Scanner(stageIn);
                                if (pipeScan.hasNextLine()) { pipeScan.nextLine(); }
                                PrintStream ps = new PrintStream(nextOut != null ? nextOut : System.out);
                                ps.println(type(cmdArgs[1]));
                                ps.flush();
                            } else {
                                ProcessBuilder pb = new ProcessBuilder(cmdArgs).directory(currentDir.toFile());
                                if (stageIn == System.in) pb.redirectInput(ProcessBuilder.Redirect.INHERIT);
                                if (isLast) pb.redirectOutput(ProcessBuilder.Redirect.INHERIT);
                                pb.redirectError(ProcessBuilder.Redirect.INHERIT);

                                Process p = pb.start();

                                // Cross-thread stream forwarding loop
                                if (stageIn != System.in) {
                                    Thread writer = new Thread(() -> {
                                        try (java.io.OutputStream out = p.getOutputStream()) {
                                            byte[] buf = new byte[1024]; int n;
                                            while ((n = stageIn.read(buf)) != -1) { out.write(buf, 0, n); out.flush(); }
                                        } catch (Exception e) {}
                                    });
                                    writer.start();
                                }

                                if (!isLast) {
                                    try (java.io.InputStream in = p.getInputStream()) {
                                        byte[] buf = new byte[1024]; int n;
                                        while ((n = in.read(buf)) != -1) { nextOut.write(buf, 0, n); nextOut.flush(); }
                                    }
                                }
                                p.waitFor();
                            }
                        } catch (Exception e) {} finally {
                            try { if (nextOut != null) nextOut.close(); } catch (Exception e) {}
                            try { if (stageIn != System.in) stageIn.close(); } catch (Exception e) {}
                        }
                    });
                    threads.add(t);
                    t.start();
                }

                for (Thread t : threads) t.join();
                continue;
            }
            // ----------------------------------------

            String command = words[0];

            if (command.equals("exit"))
                break;
            else if (command.equals("echo")) {
                String echoArgs[] = Arrays.copyOfRange(words, 1, words.length);
                System.out.println(String.join(" ", echoArgs));
            } else if (command.equals("type")) {
                System.out.println(type(words[1]));
            } else if (command.equals("pwd")) {
                System.out.println(currentDir.toString());
            } else if (command.equals("cd")) {
                change_Dir(words[1]);
            } else if (command.equals("jobs")) {
                int totalJobs = activeJobs.size();
                List<Job> toRemove = new ArrayList<>();

                int plusIdx = totalJobs - 1;
                int minusIdx = totalJobs - 2;

                for (int i = 0; i < totalJobs; i++) {
                    Job job = activeJobs.get(i);
                    boolean alive = job.process.isAlive();
                    
                    if (alive) {
                        try {
                            alive = !job.process.waitFor(0, java.util.concurrent.TimeUnit.MILLISECONDS);
                        } catch (Exception e) {}
                    }

                    // 1. Compute status and strip ampersand if the process is dead
                    String status = alive ? "Running" : "Done";
                    String paddedStatus = status + " ".repeat(24 - status.length());
                    String displayCmd = alive ? job.command : job.command.replace(" &", "");

                    char marker = ' ';
                    if (i == plusIdx) marker = '+';
                    else if (i == minusIdx) marker = '-';

                    System.out.println("[" + job.id + "]" + marker + "  " + paddedStatus + displayCmd);

                    if (!alive) {
                        toRemove.add(job);
                    }
                }
                // Prune dead jobs so they don't show up next time
                activeJobs.removeAll(toRemove);
            } else {
                executable = false;
                String pathLocation = getExecutablePath(command);

                if (executable && pathLocation != null) {
                    ProcessBuilder pb = new ProcessBuilder(words);
                    pb.directory(currentDir.toFile()); // Keep tracked directory active

                    if (outputFile != null) {
                        File outFile = currentDir.resolve(outputFile).normalize().toFile();
                        if (isStderr) {
                            // Redirect standard error to file, keep standard output on console
                            pb.redirectError(append ? ProcessBuilder.Redirect.appendTo(outFile)
                                    : ProcessBuilder.Redirect.to(outFile));
                            pb.redirectOutput(ProcessBuilder.Redirect.INHERIT);
                        } else {
                            pb.redirectOutput(append ? ProcessBuilder.Redirect.appendTo(outFile)
                                    : ProcessBuilder.Redirect.to(outFile));
                            pb.redirectError(ProcessBuilder.Redirect.INHERIT); // Keep stderr on terminal
                        }
                    } else {
                        pb.inheritIO(); // Safely wire program outputs to the console
                    }
                    Process process = pb.start();
                    if (isBackground) {
                        // 1. Calculate the smallest available job ID dynamically
                        int currentJobId = getNextJobId();

                        // 2. Print and record it
                        System.out.println("[" + currentJobId + "] " + process.pid());
                        activeJobs.add(new Job(currentJobId, process, String.join(" ", words) + " &"));
                    } else {
                        process.waitFor();
                    }
                } else {
                    // Truly not found in builtins OR the system path
                    System.out.println(command + ": command not found");
                }

            }
            if (outputFile != null) {
                System.out.flush();
                System.err.flush();
                System.setOut(originalOut);
                System.setErr(originalErr); // Reset System.err cleanly
            }
        }
    }

    public static String getExecutablePath(String command) {
        String path = System.getenv("PATH");
        if (path == null)
            return null;

        String pathDirs[] = path.split(File.pathSeparator);
        for (String dir : pathDirs) {
            File file = new File(dir, command);
            if (file.exists() && file.canExecute()) {
                executable = true;
                return file.getAbsolutePath();
            }
        }
        return null;
    }

    public static String type(String co) { // ****** */
        String built_comm[] = { "echo", "exit", "type", "pwd", "cd", "jobs" };
        // String path=System.getenv("PATH");
        // String pathDirs[]=path.split(":");

        for (int i = 0; i < built_comm.length; i++) {
            if (built_comm[i].equals(co))
                // builtin=true;
                return co + " is a shell builtin";
        }
        executable = false;
        String pathss = getExecutablePath(co);
        if (executable && pathss != null) {
            return co + " is " + pathss;
        }
        return co + ": not found ";
    }

    public static void change_Dir(String targetPathstr) { // ****** */
        Path targetPath;

        if (targetPathstr.equals("~")) {
            String homeEnv = System.getenv("HOME");
            if (homeEnv != null && !homeEnv.isEmpty())
                targetPath = Paths.get(homeEnv);
            else
                targetPath = Paths.get(System.getProperty("user.home"));
        } else {
            targetPath = currentDir.resolve(targetPathstr).normalize();
        }

        File dirFile = targetPath.toFile();
        if (dirFile.exists() && dirFile.isDirectory()) {
            currentDir = targetPath;
        } else {
            System.out.println("cd: " + targetPathstr + ": No such file or directory");
        }
    }

    public static String[] parseArguments(String input) {
        List<String> tokens = new ArrayList<>();
        StringBuilder currentToken = new StringBuilder();
        boolean singleQuotes = false;
        boolean doubleQuotes = false;
        boolean escaped = false;

        for (int i = 0; i < input.length(); i++) {
            char c = input.charAt(i);
            if (escaped) {
                currentToken.append(c);
                escaped = false;
            } else if (c == '\\' && !singleQuotes) {
                // If inside double quotes, only escape if the next char is '\' or '"'
                if (doubleQuotes) {
                    if (i + 1 < input.length() && (input.charAt(i + 1) == '\\' || input.charAt(i + 1) == '"')) {
                        escaped = true; // Actively escape the next character
                    } else {
                        currentToken.append(c); // Treat it as a literal backslash
                    }
                } else {
                    escaped = true; // Outside quotes, backslash always escapes
                }
            } else if (c == '\'' && !doubleQuotes) {
                // Toggle quote state and mark that this argument block is active
                singleQuotes = !singleQuotes;
            } else if (c == '"' && !singleQuotes) {
                doubleQuotes = !doubleQuotes;
            } else if (c == ' ' && !singleQuotes && !doubleQuotes) {
                // O1utside quotes, a space means we hit an argument boundary
                if (!currentToken.isEmpty()) {
                    tokens.add(currentToken.toString());
                    currentToken = new StringBuilder(); // Reset for next token
                }
            } else {
                // Regular character or a space inside quotes—keep it literally
                currentToken.append(c);
            }
        }

        // Don't forget to flush the last token if there is one remaining
        if (!currentToken.isEmpty()) {
            tokens.add(currentToken.toString());
        }

        return tokens.toArray(new String[0]);
    }

    private static void reapJobs() {
        int totalJobs = activeJobs.size();
        List<Job> toRemove = new ArrayList<>();

        int plusIdx = totalJobs - 1;
        int minusIdx = totalJobs - 2;

        // Give the OS a tiny 5ms window to propagate the process exit signal to the JVM handle
        if (totalJobs > 0) {
            try { Thread.sleep(5); } catch (Exception e) {}
        }

        for (int i = 0; i < totalJobs; i++) {
            Job job = activeJobs.get(i);
            boolean alive = job.process.isAlive();

            if (alive) {
                try {
                    alive = !job.process.waitFor(0, java.util.concurrent.TimeUnit.MILLISECONDS);
                } catch (Exception e) {}
            }

            if (!alive) {
                String status = "Done";
                String paddedStatus = status + " ".repeat(24 - status.length());
                String displayCmd = job.command.replace(" &", "");
                
                char marker = ' ';
                if (i == plusIdx) marker = '+';
                else if (i == minusIdx) marker = '-';

                System.out.println("[" + job.id + "]" + marker + "  " + paddedStatus + displayCmd);
                toRemove.add(job);
            }
        }
        activeJobs.removeAll(toRemove);
    }
    
}


