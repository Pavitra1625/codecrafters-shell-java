import java.util.Scanner;
public class Main {
    public static void main(String[] args) throws Exception {
        // TODO: Uncomment the code below to pass the first stage
        // System.out.print("$ ");

        Scanner sc = new Scanner(System.in);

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

            String command = line.split("\\s+")[0];

            if (command.equals("exit")) {
                break; 
            }

            System.out.println(command + ": command not found");
        }


         
    }
}
