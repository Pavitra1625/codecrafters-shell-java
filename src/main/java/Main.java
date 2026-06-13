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
                break; // EOF
            }

            String line = sc.nextLine().trim();

            if (!line.isEmpty()) {
                String command = line.split("\\s+")[0];
                System.out.println(command + ": command not found");
            }
        }


         
    }
}
