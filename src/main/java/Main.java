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
        // TODO: Uncomment the code below to pass the first stage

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

    ArrayList<String> left = new ArrayList<>();
    ArrayList<String> right = new ArrayList<>();

    for (int i = 0; i < pipeIndex; i++) {
        left.add(parts.get(i));
    }

    for (int i = pipeIndex + 1; i < parts.size(); i++) {
        right.add(parts.get(i));
    }

    String leftCmd = left.get(0);
    String rightCmd = right.get(0);

    // echo ... | command
    if (leftCmd.equals("echo")) {

        StringBuilder text = new StringBuilder();

        for (int i = 1; i < left.size(); i++) {
            if (i > 1) {
                text.append(" ");
            }
            text.append(left.get(i));
        }

        text.append("\n");

        ProcessBuilder pb = new ProcessBuilder(right);
        pb.directory(currentDirectory);

        Process process = pb.start();

        process.getOutputStream().write(text.toString().getBytes());
        process.getOutputStream().close();

        process.getInputStream().transferTo(System.out);
        process.getErrorStream().transferTo(System.err);

        process.waitFor();
        continue;
    }

    // command | type builtin
    if (rightCmd.equals("type")) {

        if (right.size() >= 2) {

            String target = right.get(1);

            if (target.equals("echo") ||
                target.equals("exit") ||
                target.equals("type") ||
                target.equals("pwd") ||
                target.equals("cd")) {

                System.out.println(target + " is a shell builtin");
            }
            else {

                boolean found = false;

                for (String dir : System.getenv("PATH").split(":")) {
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

        continue;
    }

    // normal external command pipeline
    ProcessBuilder pb1 = new ProcessBuilder(left);
    pb1.directory(currentDirectory);

    ProcessBuilder pb2 = new ProcessBuilder(right);
    pb2.directory(currentDirectory);

    Process p1 = pb1.start();
    Process p2 = pb2.start();

    Thread pipeThread = new Thread(() -> {
        try {
            p1.getInputStream().transferTo(p2.getOutputStream());
            p2.getOutputStream().close();
        } catch (Exception e) {
        }
    });

    pipeThread.start();

    p2.getInputStream().transferTo(System.out);
    p2.getErrorStream().transferTo(System.err);

    p2.waitFor();

    if (p1.isAlive()) {
        p1.destroyForcibly();
    }

    pipeThread.join();

    continue;
}
            else if (command.equals("exit")) {
                break; 
            }
            else if (command.equals("echo")) {

                int redirectIndex = -1;

                for (int i = 1; i < parts.size(); i++) {
                    String p = parts.get(i);

                    if (p.equals(">") ||
                        p.equals("1>") ||
                        p.equals(">>") ||
                        p.equals("1>>") ||
                        p.equals("2>") ||
                        p.equals("2>>")) {

                        redirectIndex = i;
                        break;
                    }
                }

                StringBuilder output = new StringBuilder();

                int end = (redirectIndex == -1)
                        ? parts.size()
                        : redirectIndex;

                for (int i = 1; i < end; i++) {
                    if (i > 1) {
                        output.append(" ");
                    }
                    output.append(parts.get(i));
                }

                if (redirectIndex == -1) {
                    System.out.println(output);
                }
                else {

                    String op = parts.get(redirectIndex);
                    String fileName = parts.get(redirectIndex + 1);

                    // > or 1>
                    if (op.equals(">") || op.equals("1>")) {

                        try (PrintWriter writer = new PrintWriter(fileName)) {
                            writer.println(output);
                        }
                    }

                    // >> or 1>>
                    else if (op.equals(">>") || op.equals("1>>")) {

                        try (BufferedWriter writer =
                                new BufferedWriter(
                                    new FileWriter(fileName, true))) {

                            writer.write(output.toString());
                            writer.newLine();
                        }
                    }

                    // 2>
                    else if (op.equals("2>")) {

                        try (PrintWriter writer = new PrintWriter(fileName)) {
                        }

                        System.out.println(output);
                    }
                    else if (op.equals("2>>")) {

                        try (BufferedWriter writer =
                                new BufferedWriter(
                                    new FileWriter(fileName, true))) {
                        }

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
                }
                else if (path.startsWith("/")) {
                    newDir = new File(path);
                }
                else {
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

                    if (parts.get(i).equals(">") ||
                        parts.get(i).equals("1>")) {

                        stdoutRedirect = i;
                        appendStdout = false;
                    }

                    else if (parts.get(i).equals(">>") ||
                            parts.get(i).equals("1>>")) {

                        stdoutRedirect = i;
                        appendStdout = true;
                    }

                    else if (parts.get(i).equals("2>")) {
                        stderrRedirect = i;
                        appendStderr = false;
                    }

                    else if (parts.get(i).equals("2>>")) {
                        stderrRedirect = i;
                        appendStderr = true;
                    }
                }

                ArrayList<String> commandParts = new ArrayList<>();

                for (int i = 0; i < parts.size(); i++) {

                    if (parts.get(i).equals(">") ||
                        parts.get(i).equals("1>") ||
                        parts.get(i).equals(">>") ||
                        parts.get(i).equals("1>>") ||
                        parts.get(i).equals("2>") ||
                        parts.get(i).equals("2>>")) {

                        i++; // skip filename after redirect operator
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
                                pb.redirectOutput(
                                    ProcessBuilder.Redirect.appendTo(
                                        new File(fileName)
                                    )
                                );
                            } else {
                                pb.redirectOutput(new File(fileName));
                            }
                        }

                        if (stderrRedirect != -1) {

                        String fileName = parts.get(stderrRedirect + 1);

                        if (appendStderr) {
                            pb.redirectError(
                                ProcessBuilder.Redirect.appendTo(
                                    new File(fileName)
                                )
                            );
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
