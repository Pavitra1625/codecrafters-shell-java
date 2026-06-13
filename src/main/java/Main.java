import java.io.BufferedReader;
import java.io.InputStreamReader;
import java.util.Scanner;
public class Main {
    public static void main(String[] args) throws Exception {
        // TODO: Uncomment the code below to pass the first stage
        System.out.print("$ ");

        Scanner sc = new Scanner(System.in);

        while (true) {

            System.out.print("$ ");

            String input = sc.nextLine();

            if (input.equals("exit 0")) {
                break;
            }

            System.out.println(input + ": command not found");
        }

        BufferedReader reader = new BufferedReader(new InputStreamReader(System.in));
        String s = reader.readLine();
        while (s != null) {
            System.out.println(s + ": command not found");
            System.out.print("$ ");
            s = reader.readLine();
        }


         
    }
}
