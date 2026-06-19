import java.io.BufferedWriter;
import java.io.File;
import java.io.FileWriter;
import java.io.PrintWriter;
import java.util.ArrayList;
import java.util.Scanner;

public class Main {
    static ArrayList<String> parse(String line) {
        ArrayList<String> parts = new ArrayList<>();

        StringBuilder current = new StringBuilder();
        boolean inSingleQuote = false;
        boolean inDoubleQuote = false;

        for (int i = 0; i < line.length(); i++) {
            char ch = line.charAt(i);

            if (ch == '\\' && inDoubleQuote) {
                if (i + 1 < line.length()) {
                    char next = line.charAt(i + 1);
                    if (next == '"' || next == '\\') {
                        current.append(next);
                        i++;
                    } else {
                        current.append('\\');
                    }
                }
            }
            else if (ch == '|' && !inSingleQuote && !inDoubleQuote) {
                if (current.length() > 0) {
                    parts.add(current.toString());
                    current.setLength(0);
                }
                parts.add("|");
            }
            else if (ch == '\\' && !inSingleQuote && !inDoubleQuote) {
                if (i + 1 < line.length()) {
                    current.append(line.charAt(i + 1));
                    i++;
                }
            }
            else if (ch == '\'' && !inDoubleQuote) {
                inSingleQuote = !inSingleQuote;
            }
            else if (ch == '"' && !inSingleQuote) {
                inDoubleQuote = !inDoubleQuote;
            }
            else if (Character.isWhitespace(ch)
                    && !inSingleQuote
                    && !inDoubleQuote) {

                if (current.length() > 0) {
                    parts.add(current.toString());
                    current.setLength(0);
                }
            }
            else {
                current.append(ch);
            }
        }

        if (current.length() > 0) {
            parts.add(current.toString());
        }

        return parts;
    }

    public static void main(String[] args) throws Exception {
        Scanner sc = new Scanner(System.in);
        File currentDirectory = new File(System.getProperty("user.dir"));

        while (true) {
            System.out.print("$ ");
            System.out.flush();

            if (!sc.hasNextLine()) {
                break;
            }

            String line = sc.nextLine().trim();

            if (line.isEmpty()) {
                continue;
            }

            ArrayList<String> parts = parse(line);
            String command = parts.get(0);

            int pipeIndex = -1;

            for (int i = 0; i < parts.size(); i++) {
                if (parts.get(i).equals("|")) {
                    pipeIndex = i;
                    break;
                }
            }

            if (pipeIndex != -1) {
                ArrayList<String> left = new ArrayList<>(parts.subList(0, pipeIndex));
                ArrayList<String> right = new ArrayList<>(parts.subList(pipeIndex + 1, parts.size()));

                String leftCmd = left.get(0);
                String rightCmd = right.get(0);

                boolean isLeftBuiltin = leftCmd.equals("echo") || leftCmd.equals("type") || leftCmd.equals("pwd") || leftCmd.equals("exit") || leftCmd.equals("cd");
                boolean isRightBuiltin = rightCmd.equals("echo") || rightCmd.equals("type") || rightCmd.equals("pwd") || rightCmd.equals("exit") || rightCmd.equals("cd");

                java.io.PipedOutputStream pipedOut = new java.io.PipedOutputStream();
                java.io.PipedInputStream pipedIn = new java.io.PipedInputStream(pipedOut);

                Process p1 = null;
                Thread leftThread = null;

                // --- 1. HANDLE LEFT COMMAND ---
                if (isLeftBuiltin) {
                    leftThread = new Thread(() -> {
                        try (java.io.PrintStream ps = new java.io.PrintStream(pipedOut)) {
                            if (leftCmd.equals("echo")) {
                                StringBuilder text = new StringBuilder();
                                for (int i = 1; i < left.size(); i++) {
                                    if (i > 1) text.append(" ");
                                    text.append(left.get(i));
                                }
                                ps.println(text);
                            } else if (leftCmd.equals("pwd")) {
                                ps.println(currentDirectory.getCanonicalPath());
                            } else if (leftCmd.equals("type") && left.size() > 1) {
                                String target = left.get(1);
                                if (target.equals("echo") || target.equals("exit") || target.equals("type") || target.equals("pwd") || target.equals("cd")) {
                                    ps.println(target + " is a shell builtin");
                                } else {
                                    boolean found = false;
                                    for (String dir : System.getenv("PATH").split(":")) {
                                        File file = new File(dir, target);
                                        if (file.exists() && file.canExecute()) {
                                            ps.println(target + " is " + file.getAbsolutePath());
                                            found = true;
                                            break;
                                        }
                                    }
                                    if (!found) ps.println(target + ": not found");
                                }
                            }
                        } catch (Exception e) {}
                    });
                    leftThread.start();
                } else {
                    try {
                        ProcessBuilder pb1 = new ProcessBuilder(left).directory(currentDirectory);
                        p1 = pb1.start();
                    } catch (Exception e) {
                        System.out.println(leftCmd + ": command not found");
                        continue;
                    }
                }

                // --- 2. HANDLE RIGHT COMMAND ---
                if (isRightBuiltin) {
                    Process finalP1 = p1;
                    new Thread(() -> {
                        try (java.io.InputStream in = isLeftBuiltin ? pipedIn : finalP1.getInputStream()) {
                            byte[] buf = new byte[4096];
                            while (in.read(buf) != -1) {} // Drain left output to prevent deadlocks
                        } catch (Exception e) {}
                    }).start();

                    if (rightCmd.equals("type") && right.size() > 1) {
                        String target = right.get(1);
                        if (target.equals("echo") || target.equals("exit") || target.equals("type") || target.equals("pwd") || target.equals("cd")) {
                            System.out.println(target + " is a shell builtin");
                        } else {
                            boolean found = false;
                            for (String dir : System.getenv("PATH").split(":")) {
                                File file = new File(dir, target);
                                if (file.exists() && file.canExecute()) {
                                    System.out.println(target + " is " + file.getAbsolutePath());
                                    found = true;
                                    break;
                                }
                            }
                            if (!found) System.out.println(target + ": not found");
                        }
                    } else if (rightCmd.equals("echo")) {
                        StringBuilder text = new StringBuilder();
                        for (int i = 1; i < right.size(); i++) {
                            if (i > 1) text.append(" ");
                            text.append(right.get(i));
                        }
                        System.out.println(text);
                    } else if (rightCmd.equals("pwd")) {
                        System.out.println(currentDirectory.getCanonicalPath());
                    }

                    if (p1 != null) p1.waitFor();

                } else {
                    try {
                        ProcessBuilder pb2 = new ProcessBuilder(right).directory(currentDirectory);
                        Process p2 = pb2.start();

                        Process finalP1 = p1;
                        Thread pipeThread = new Thread(() -> {
                            try (java.io.InputStream in = isLeftBuiltin ? pipedIn : finalP1.getInputStream();
                                 java.io.OutputStream out = p2.getOutputStream()) {
                                
                                byte[] buffer = new byte[4096];
                                int read;
                                while ((read = in.read(buffer)) != -1) {
                                    out.write(buffer, 0, read);
                                    out.flush();
                                }
                            } catch (Exception e) {}
                        });
                        pipeThread.start();

                        p2.getInputStream().transferTo(System.out);
                        p2.getErrorStream().transferTo(System.err);
                        p2.waitFor();

                        if (finalP1 != null && finalP1.isAlive()) finalP1.destroyForcibly();
                        pipeThread.join();
                    } catch (Exception e) {
                        System.out.println(rightCmd + ": command not found");
                    }
                }

                if (leftThread != null) leftThread.join();
                continue;
            }
            else if (command.equals("exit")) {
                break; 
            }
            else if (command.equals("echo")) {
                int redirectIndex = -1;

                for (int i = 1; i < parts.size(); i++) {
                    String p = parts.get(i);
                    if (p.equals(">") || p.equals("1>") || p.equals(">>") || p.equals("1>>") || p.equals("2>") || p.equals("2>>")) {
                        redirectIndex = i;
                        break;
                    }
                }

                StringBuilder output = new StringBuilder();
                int end = (redirectIndex == -1) ? parts.size() : redirectIndex;

                for (int i = 1; i < end; i++) {
                    if (i > 1) {
                        output.append(" ");
                    }
                    output.append(parts.get(i));
                }

                if (redirectIndex == -1) {
                    System.out.println(output);
                } else {
                    String op = parts.get(redirectIndex);
                    String fileName = parts.get(redirectIndex + 1);

                    if (op.equals(">") || op.equals("1>")) {
                        try (PrintWriter writer = new PrintWriter(fileName)) {
                            writer.println(output);
                        }
                    } else if (op.equals(">>") || op.equals("1>>")) {
                        try (BufferedWriter writer = new BufferedWriter(new FileWriter(fileName, true))) {
                            writer.write(output.toString());
                            writer.newLine();
                        }
                    } else if (op.equals("2>")) {
                        try (PrintWriter writer = new PrintWriter(fileName)) {}
                        System.out.println(output);
                    } else if (op.equals("2>>")) {
                        try (BufferedWriter writer = new BufferedWriter(new FileWriter(fileName, true))) {}
                        System.out.println(output);
                    }
                }
            }
            else if (command.equals("cd")) {
                if (parts.size() < 2) {
                    continue;
                }

                String path = parts.get(1);
                File newDir;

                if (path.equals("~")) {
                    newDir = new File(System.getenv("HOME"));
                } else if (path.startsWith("/")) {
                    newDir = new File(path);
                } else {
                    newDir = new File(currentDirectory, path);
                }

                if (newDir.exists() && newDir.isDirectory()) {
                    currentDirectory = newDir.getCanonicalFile();
                } else {
                    System.out.println("cd: " + path + ": No such file or directory");
                }
            }
            else if (command.equals("pwd")) {
                System.out.println(currentDirectory.getCanonicalPath());
            }
            else if (command.equals("type")) {
                if (parts.size() < 2) {
                    continue;
                }
                String target = parts.get(1);
                
                if (target.equals("echo") || target.equals("exit") || target.equals("type") || target.equals("pwd") || target.equals("cd")) {
                    System.out.println(target + " is a shell builtin");
                } 
                else {
                    String pathEnv = System.getenv("PATH");
                    String[] directories = pathEnv.split(":");
                    boolean found = false;

                    for (String dir : directories) {
                        File file = new File(dir, target);

                        if (file.exists() && file.canExecute()) {
                            System.out.println(target + " is " + file.getAbsolutePath());
                            found = true;
                            break;
                        }
                    }

                    if (!found) {
                        System.out.println(target + ": not found");
                    }
                }
            }
            else {
                boolean found = false;
                int stdoutRedirect = -1;
                int stderrRedirect = -1;
                boolean appendStdout = false;
                boolean appendStderr = false;

                for (int i = 0; i < parts.size(); i++) {
                    if (parts.get(i).equals(">") || parts.get(i).equals("1>")) {
                        stdoutRedirect = i;
                        appendStdout = false;
                    } else if (parts.get(i).equals(">>") || parts.get(i).equals("1>>")) {
                        stdoutRedirect = i;
                        appendStdout = true;
                    } else if (parts.get(i).equals("2>")) {
                        stderrRedirect = i;
                        appendStderr = false;
                    } else if (parts.get(i).equals("2>>")) {
                        stderrRedirect = i;
                        appendStderr = true;
                    }
                }

                ArrayList<String> commandParts = new ArrayList<>();

                for (int i = 0; i < parts.size(); i++) {
                    if (parts.get(i).equals(">") || parts.get(i).equals("1>") ||
                        parts.get(i).equals(">>") || parts.get(i).equals("1>>") ||
                        parts.get(i).equals("2>") || parts.get(i).equals("2>>")) {
                        i++; 
                        continue;
                    }
                    commandParts.add(parts.get(i));
                }

                for (String dir : System.getenv("PATH").split(":")) {
                    File file = new File(dir, command);

                    if (file.exists() && file.canExecute()) {
                        found = true;
                        ProcessBuilder pb = new ProcessBuilder(commandParts);
                        pb.directory(currentDirectory);

                        if (stdoutRedirect != -1) {
                            String fileName = parts.get(stdoutRedirect + 1);
                            if (appendStdout) {
                                pb.redirectOutput(ProcessBuilder.Redirect.appendTo(new File(fileName)));
                            } else {
                                pb.redirectOutput(new File(fileName));
                            }
                        }

                        if (stderrRedirect != -1) {
                            String fileName = parts.get(stderrRedirect + 1);
                            if (appendStderr) {
                                pb.redirectError(ProcessBuilder.Redirect.appendTo(new File(fileName)));
                            } else {
                                pb.redirectError(new File(fileName));
                            }
                        }

                        Process process = pb.start();

                        if (stdoutRedirect == -1) {
                            process.getInputStream().transferTo(System.out);
                        }
                        if (stderrRedirect == -1) {
                            process.getErrorStream().transferTo(System.err);
                        }

                        process.waitFor();
                        break;
                    }
                }

                if (!found) {
                    System.out.println(command + ": command not found");
                }
            }
        }
    }
}