package net.runelite.client.plugins.microbot.util.antiban.ui;

import net.runelite.client.ui.ClientTheme;
import net.runelite.client.plugins.microbot.Microbot;
import net.runelite.client.plugins.microbot.util.antiban.AntibanPlugin;
import net.runelite.client.plugins.microbot.util.antiban.Rs2Antiban;
import net.runelite.client.plugins.microbot.util.antiban.Rs2AntibanSettings;
import net.runelite.client.plugins.microbot.util.antiban.enums.Activity;
import net.runelite.client.plugins.microbot.util.antiban.enums.ActivityIntensity;
import net.runelite.client.plugins.microbot.util.antiban.enums.Category;
import net.runelite.client.plugins.microbot.util.antiban.enums.PlayStyle;
import net.runelite.client.ui.FontManager;
import net.runelite.client.ui.ColorScheme;
import net.runelite.client.ui.PluginPanel;
import net.runelite.client.util.ImageUtil;

import javax.swing.*;
import java.awt.*;
import java.awt.event.ActionEvent;
import java.awt.event.ActionListener;
import java.awt.geom.AffineTransform;
import java.awt.image.BufferedImage;

/**
 * The MasterPanel is a user interface panel for configuring anti-ban settings.
 *
 * <p>
 * This panel allows users to adjust settings related to the anti-ban system, such as enabling micro-breaks,
 * adjusting action cooldown probabilities, and configuring behavioral simulations like fatigue or attention span.
 * The panel is divided into different categories, each focusing on specific aspects of anti-ban behavior,
 * including activity settings, mouse behavior, and cooldown management.
 * </p>
 *
 * <p>
 * Users can interact with various checkboxes and sliders to tailor the bot's anti-ban features to their preferences,
 * making it behave more like a human player during automated tasks.
 * </p>
 *
 * <h3>Main Features:</h3>
 * <ul>
 *   <li>Enable or disable anti-ban features like action cooldowns and micro-breaks.</li>
 *   <li>Customize the bot's behavior with random intervals, dynamic activity, and simulated fatigue.</li>
 *   <li>Adjust the duration and probability of micro-breaks and action cooldowns.</li>
 *   <li>Fine-tune mouse behavior, including natural movements and random actions.</li>
 *   <li>View real-time information about the current play style, activity, and bot status.</li>
 * </ul>
 *
 * <p>
 * This panel is automatically integrated into the bot's user interface and does not require manual initialization by the user.
 * </p>
 */
public class MasterPanel extends PluginPanel {
    private static final int BOUNDARY_RIGHT = 150; // Adjust for how far you want the GIF to move
    private static final int BOUNDARY_LEFT = 0;
    // Additional Info Panel
    private final JLabel playStyleLabel = new JLabel("Play Style: " + (Rs2Antiban.getPlayStyle() != null ? Rs2Antiban.getPlayStyle().getName() : "null"));
    private final JLabel playStyleChangeLabel = new JLabel("Play Style Change: " + (Rs2Antiban.getPlayStyle() != null ? Rs2Antiban.getPlayStyle().getTimeLeftUntilNextSwitch() : "null"));
    private final JLabel profileLabel = new JLabel("Category: " + (Rs2Antiban.getCategory() != null ? Rs2Antiban.getCategory().getName() : "null"));
    private final JLabel activityLabel = new JLabel("Activity: " + (Rs2Antiban.getActivity() != null ? Rs2Antiban.getActivity().getMethod() : "null"));
    private final JLabel activityIntensityLabel = new JLabel("Activity Intensity: " + (Rs2Antiban.getActivityIntensity() != null ? Rs2Antiban.getActivityIntensity().getName() : "null"));
    private final JLabel busyLabel = new JLabel("Busy: null");
    private volatile String busyText = "Busy: null";
    private final boolean isFlipped = false; // Track if the image is flipped
    private final FlippableLabel label;
    private final JLayeredPane layeredPane; // Use a layered pane for positioning the GIF
    GeneralPanel generalPanel = new GeneralPanel();
    ActivityPanel activityPanel = new ActivityPanel();
    ProfilePanel profilePanel = new ProfilePanel();
    MousePanel mousePanel = new MousePanel();
    MicroBreakPanel microBreakPanel = new MicroBreakPanel();
    CooldownPanel cooldownPanel = new CooldownPanel();
    JButton resetButton = new JButton("Reset");
    private int xPosition = 0;
    private int xVelocity = 1; // Change this value to control the speed of movement

    public MasterPanel() {
        setLayout(new BorderLayout());

        // Create the CardPanel (which contains the CardLayout)
        CardPanel cardPanel = new CardPanel();

        // Add panels to the CardPanel with unique names
        cardPanel.addPanel(generalPanel, "General");
        cardPanel.addPanel(activityPanel, "Activity");
        cardPanel.addPanel(profilePanel, "Profile");
        cardPanel.addPanel(mousePanel, "Mouse");
        cardPanel.addPanel(microBreakPanel, "MicroBreak");
        cardPanel.addPanel(cooldownPanel, "Cooldown");

        // Create the NavigationPanel and pass the CardPanel to it
        NavigationPanel navigationPanel = new NavigationPanel(cardPanel);

        JPanel headerPanel = createHeaderPanel(navigationPanel);
        JPanel mainDisplayPanel = new JPanel();

        mainDisplayPanel.add(cardPanel);
        mainDisplayPanel.setLayout(new BoxLayout(mainDisplayPanel, BoxLayout.Y_AXIS));
        mainDisplayPanel.add(createInfoPanel());
        mainDisplayPanel.add(Box.createVerticalStrut(100));
        mainDisplayPanel.add(new Box(BoxLayout.Y_AXIS));
        layeredPane = new JLayeredPane();
        layeredPane.setPreferredSize(new Dimension(250, 32));

        // Create and position the GIF JLabel
        ImageIcon icon = new ImageIcon(Rs2Antiban.class.getResource("walkingduckparty.gif"));
        label = new FlippableLabel(icon);
        label.setBounds(xPosition, 0, icon.getIconWidth(), icon.getIconHeight()); // Initial position
        layeredPane.add(label, JLayeredPane.DEFAULT_LAYER); // Add label to the default layer
        mainDisplayPanel.add(layeredPane);

        // Timer to move the GIF back and forth
        Timer timer = new Timer(80, new ActionListener() { // Update every 20ms (50fps)
            @Override
            public void actionPerformed(ActionEvent e) {
                // Update the position
                xPosition += xVelocity;

                // Check boundaries and reverse direction if needed
                if (xPosition >= 250 || xPosition <= BOUNDARY_LEFT) {
                    xVelocity = -xVelocity; // Reverse direction
                    label.flip(); // Flip the image when direction changes
                }

                // Update the label's position
                label.updatePosition(xPosition);
            }
        });
        timer.start(); // Start the movement timer


        add(headerPanel, BorderLayout.NORTH);
        add(mainDisplayPanel, BorderLayout.CENTER);
        add(resetButton, BorderLayout.SOUTH);

        cardPanel.showPanel("General");
        setupResetButton();

    }

    private JPanel createHeaderPanel(NavigationPanel navigationPanel) {
        // load your image (resource or file)
        BufferedImage icon = ImageUtil.loadImageResource(
                AntibanPlugin.class, "antibanHeader.png");

        // we don't need to pre-scale it here; let paintComponent handle resizing
        Image bgImage = icon;
        JPanel titlePanel = new JPanel(new BorderLayout());
        // “rubber-duck” yellow; feel free to tweak the RGB if you want
        titlePanel.setBackground(ClientTheme.classicOr(new Color(255, 223, 0), ColorScheme.BRAND_ORANGE));
        // label-only, centered
        JLabel titleLabel = new JLabel("ANTIBAN", SwingConstants.CENTER);
        titleLabel.setFont(FontManager.getRunescapeBoldFont().deriveFont(32.0f));
        titleLabel.setForeground(Color.BLACK);
        // add some vertical padding
        titleLabel.setBorder(BorderFactory.createEmptyBorder(1, 0, 1, 0));
        titlePanel.add(titleLabel, BorderLayout.CENTER);

        // use our custom panel
        BackgroundPanel headerPanel = new BackgroundPanel(bgImage);
        headerPanel.setBackground(ClientTheme.classicOr(new Color(27, 27, 27), ColorScheme.DARKER_GRAY_COLOR));  // fallback color

        // your title label
        JLabel headerLabel = new JLabel("", SwingConstants.CENTER);
        headerLabel.setVerticalTextPosition(SwingConstants.BOTTOM);
        headerLabel.setHorizontalTextPosition(SwingConstants.CENTER);
        headerLabel.setFont(FontManager.getRunescapeBoldFont().deriveFont(36.0f));
        headerLabel.setBorder(BorderFactory.createEmptyBorder(30, 0, 30, 0));
        // (optionally) make the text opaque or give it a contrasting color
        headerLabel.setForeground(Color.BLACK);



        // add components on top of the background
        headerPanel.add(headerLabel, BorderLayout.NORTH);
        headerPanel.add(navigationPanel, BorderLayout.SOUTH);

        // Create a wrapper panel for the title and header
        JPanel wrapperPanel = new JPanel(new BorderLayout());
        wrapperPanel.setBackground(ClientTheme.classicOr(new Color(27, 27, 27), ColorScheme.DARKER_GRAY_COLOR)); // Set the background color
        wrapperPanel.add(titlePanel, BorderLayout.NORTH);
        wrapperPanel.add(headerPanel, BorderLayout.CENTER);


        return wrapperPanel;
    }

    //set up the reset button to reset all settings
    public void setupResetButton() {
        resetButton.addActionListener(e -> {
            Rs2Antiban.resetAntibanSettings(true);
            Rs2AntibanSettings.saveToProfile();
            loadSettings();
        });
    }

    public void loadSettings() {
        // Load settings from the settings object and set the checkboxes accordingly
        generalPanel.updateValues();
        activityPanel.updateValues();
        profilePanel.updateValues();
        mousePanel.updateValues();
        microBreakPanel.updateValues();
        cooldownPanel.updateValues();

        if (!Microbot.isLoggedIn())
            return;

        PlayStyle playStyle = Rs2Antiban.getPlayStyle();
        Category category = Rs2Antiban.getCategory();
        Activity activity = Rs2Antiban.getActivity();
        ActivityIntensity activityIntensity = Rs2Antiban.getActivityIntensity();

        playStyleLabel.setText("Play Style: " + (playStyle != null ? playStyle.getName() : "null"));
        playStyleChangeLabel.setText("Play Style Change: " + (playStyle != null ? playStyle.getTimeLeftUntilNextSwitch() : "null"));
        profileLabel.setText("Category: " + (category != null ? category.getName() : "null"));
        activityLabel.setText("Activity: " + (activity != null ? activity.getMethod() : "null"));
        activityIntensityLabel.setText("Activity Intensity: " + (activityIntensity != null ? activityIntensity.getName() : "null"));
        busyLabel.setText(busyText);
    }

    public void refreshBusyState() {
        Category category = Rs2Antiban.getCategory();
        busyText = "Busy: " + (category != null ? category.isBusy() : "null");
    }

    private JPanel createInfoPanel() {
        JPanel panel = new JPanel(new GridBagLayout());
        panel.setBorder(BorderFactory.createTitledBorder("Additional Info"));

        GridBagConstraints gbc = new GridBagConstraints();
        gbc.gridx = 0;
        gbc.gridy = GridBagConstraints.RELATIVE;
        gbc.anchor = GridBagConstraints.WEST;
        gbc.insets = new Insets(5, 5, 5, 5);

        panel.add(playStyleLabel, gbc);
        panel.add(playStyleChangeLabel, gbc);
        panel.add(profileLabel, gbc);
        panel.add(activityLabel, gbc);
        panel.add(activityIntensityLabel, gbc);
        panel.add(busyLabel, gbc);

        return panel;
    }

    // Custom JLabel class that supports flipping the image
    private class FlippableLabel extends JLabel {
        private boolean isFlipped = false;

        public FlippableLabel(ImageIcon icon) {
            super(icon);
            setDoubleBuffered(true); // Enable double buffering to prevent flickering
        }

        public void flip() {
            isFlipped = !isFlipped;
            repaint(); // Request a repaint to apply the flip
        }

        public void updatePosition(int x) {
            // Safely update the label position without interfering with other UI events
            SwingUtilities.invokeLater(() -> setBounds(x, getY(), getWidth(), getHeight()));
        }

        @Override
        protected void paintComponent(Graphics g) {
            Graphics2D g2d = (Graphics2D) g.create(); // Create a copy of Graphics2D to avoid modifying the original

            if (isFlipped) {
                // Apply horizontal flip by flipping the x-axis
                AffineTransform transform = AffineTransform.getScaleInstance(-1, 1);
                transform.translate(-getWidth(), 0);
                g2d.setTransform(transform);
            }

            super.paintComponent(g2d); // Let JLabel handle the image rendering
            g2d.dispose(); // Dispose of the copy to release resources
        }
    }
}
