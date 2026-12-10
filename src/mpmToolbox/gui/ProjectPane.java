package mpmToolbox.gui;

import com.alee.api.data.CompassDirection;
import com.alee.extended.dock.SidebarButtonVisibility;
import com.alee.extended.dock.WebDockableFrame;
import com.alee.extended.dock.WebDockablePane;
import com.alee.extended.tab.DocumentData;
import com.alee.extended.tab.WebDocumentPane;
import com.alee.laf.panel.WebPanel;
import com.alee.managers.style.StyleId;
import meico.mei.Mei;
import meico.midi.Midi;
import meico.mpm.Mpm;
import meico.msm.Msm;
import mpmToolbox.projectData.audio.Audio;
import mpmToolbox.projectData.ProjectData;
import mpmToolbox.gui.audio.MeasurementData;
import mpmToolbox.gui.audio.AudioDocumentData;
import mpmToolbox.gui.audio.utilities.CsvImportDialog;
import mpmToolbox.gui.mpmTree.MpmDockableFrame;
import mpmToolbox.gui.mpmTree.MpmTree;
import mpmToolbox.gui.mpmTree.MpmTreeNode;
import mpmToolbox.gui.msmTree.MsmTree;
import mpmToolbox.gui.msmTree.MsmTreeNode;
import mpmToolbox.projectData.score.Score;
import mpmToolbox.gui.score.ScoreDocumentData;
import mpmToolbox.projectData.score.ScorePage;
import mpmToolbox.gui.syncPlayer.SyncPlayer;
import mpmToolbox.supplementary.Tools;
import nu.xom.Element;
import nu.xom.Elements;
import nu.xom.ParsingException;
import org.xml.sax.SAXException;

import javax.sound.midi.MidiUnavailableException;
import javax.xml.parsers.ParserConfigurationException;
import java.io.File;
import java.io.IOException;
import java.util.ArrayList;

/**
 * A GUI pane wrapper class around ProjectData.
 * @author Axel Berndt
 */
public class ProjectPane extends WebDockablePane {
    private final MpmToolbox parent;

    private final ProjectData data;                                                         // the actual project data

    private final WebDocumentPane<DocumentData<WebPanel>> tabs = new WebDocumentPane<>();   // this contains the components displayed in the center under certain tabs

    private final MsmTree msmTree;
    private final MpmDockableFrame mpmDockableFrame;
    private final WebDockableFrame playerFrame = new WebDockableFrame("playerFrame", "Sync Player");
    private SyncPlayer syncPlayer = null;
    private ScoreDocumentData scoreFrame = null;
    private AudioDocumentData audioFrame = null;

    /**
     * constructor
     * @param msm
     * @param parent
     */
    public ProjectPane(Msm msm, MpmToolbox parent) {
        super();
        this.parent = parent;
        this.data = new ProjectData(msm);
        this.msmTree = new MsmTree(this);
        this.mpmDockableFrame = new MpmDockableFrame(this);
        this.makeGUI();
    }

    /**
     * constructor, the MIDI input is converted to MSM
     * @param midi
     * @param parent
     */
    public ProjectPane(Midi midi, MpmToolbox parent) {
        super();
        this.parent = parent;
        this.data = new ProjectData(midi.exportMsm());
        this.msmTree = new MsmTree(this);
        this.mpmDockableFrame = new MpmDockableFrame(this);
        this.makeGUI();
    }

    /**
     * constructor, the MEI input is converted to MSM and MPM;
     * if the MEI has more than one mdiv, only the first is converted to MSM and MPM;
     * use mei.exportMsmMpm() directly and choose the desired MSM from the output to instantiate a ProgramData object.
     * @param mei
     * @param parent
     */
    public ProjectPane(Mei mei, MpmToolbox parent) {
        super();
        this.parent = parent;
        this.data = new ProjectData(mei);
        this.msmTree = new MsmTree(this);
        this.mpmDockableFrame = new MpmDockableFrame(this);
        this.makeGUI();
    }

    /**
     * constructor, instantiate a project from a project file
     * @param file
     * @param parent
     * @throws SAXException
     * @throws ParsingException
     * @throws ParserConfigurationException
     * @throws IOException
     */
    public ProjectPane(File file, MpmToolbox parent) throws SAXException, ParsingException, ParserConfigurationException, IOException {
        super();
        this.parent = parent;
        this.data = new ProjectData(file);
        this.msmTree = new MsmTree(this);
        this.mpmDockableFrame = new MpmDockableFrame(this);
        this.makeGUI();
    }

    /**
     * a getter for the parent MPM Toolbox
     * @return
     */
    public MpmToolbox getParentMpmToolbox() {
        return this.parent;
    }

    /**
     * a helper method for the constructors to generate the GUI
     */
    private void makeGUI() {
//        this.registerSettings(new Configuration("MyDockablePane", "state"));    // save (MyDockablePane.xml in user home directory if not set different) and reproduce the state on restart (https://github.com/mgarin/weblaf/wiki/How-to-use-WebDockablePane#saverestore-state)
        this.setStyleId(StyleId.dockablepaneCompact);                       // a more compact styling of the dockable pane elements
        this.setSidebarButtonVisibility(SidebarButtonVisibility.always);

        this.makePlayerFrame();                                             // the Sync Player in a dockable pane

        this.addFrame(this.msmTree.getDockableFrame());                     // add the MSM tree to the UI
        this.addFrame(this.mpmDockableFrame);                               // the MPM tree is displayed in a dockable pane

        // fill the content pane in the center
//        this.tabs.openDocument(new DocumentData<>("TestTab", "Test Tab", new WebButton("Test")));
        this.tabs.openDocument(this.makeScoreFrame());
        this.tabs.openDocument(this.makeAudioFrame());
        this.tabs.setSelected(this.scoreFrame);

        this.setContent(this.tabs);     // this will fill the free space of the docking pane that is not occupied by a WebDockableFrame, this can be anything JComponent-based
    }

    /**
     * the Sync Player frame
     */
    private void makePlayerFrame() {
//        this.playerFrame.setIcon(Icons.table);
        this.playerFrame.setClosable(false);                                   // when closed the frame disappears and cannot be reopened by the user, thus, this is set false
        this.playerFrame.setMaximizable(false);                                // it is also set to not maximizable
        this.playerFrame.setPosition(CompassDirection.south);

        try {
            this.syncPlayer = new SyncPlayer(this);
        } catch (MidiUnavailableException e) {
            e.printStackTrace();
            return;
        }

        this.playerFrame.add(this.syncPlayer);
        this.addFrame(this.playerFrame);
    }

    /**
     * this method sets up the scoreDockFrame
     * @return
     */
    private ScoreDocumentData makeScoreFrame() {
        this.scoreFrame = new ScoreDocumentData(this);
        return this.scoreFrame;
    }

    /**
     * this method sets up the audioDockFrame
     * @return
     */
    private AudioDocumentData makeAudioFrame() {
        this.audioFrame = new AudioDocumentData(this);
        return this.audioFrame;
    }

    /**
     * provides access to the audio analysis frame
     * @return
     */
    public AudioDocumentData getAudioFrame() {
        return this.audioFrame;
    }

    /**
     * access the project data
     * @return
     */
    public ProjectData getProjectData() {
        return this.data;
    }

    /**
     * get the project file
     * @return
     */
    public File getFile() {
        return this.data.getFile();
    }

    /**
     * access the Msm object
     * @return
     */
    public Msm getMsm() {
        return this.data.getMsm();
    }

    /**
     * access the MSM tree
     * @return
     */
    public MsmTree getMsmTree() {
        return this.msmTree;
    }

    /**
     * add an MPM to the Project
     * @param mpm
     */
    public void setMpm(Mpm mpm) {
        this.getProjectData().setMpm(mpm);
        this.mpmDockableFrame.setMpm(mpm);

        this.syncPlayer.updatePerformanceList();
    }

    /**
     * delete the MPM from this project
     */
    public void removeMpm() {
        if (this.getMpm() == null)
            return;
        this.mpmDockableFrame.removeMpm();
        this.data.removeMpm();
        this.repaintScoreDisplay();
    }

    /**
     * access the Mpm object
     * @return
     */
    public Mpm getMpm() {
        return this.data.getMpm();
    }

    /**
     * a getter for the MPM tree
     * @return
     */
    public MpmTree getMpmTree() {
        return this.mpmDockableFrame.getMpmTree();
    }

    /**
     * a getter for the MPM tree container
     */
    public WebDockableFrame getMpmDockableFrame() {
        return this.mpmDockableFrame;
    }

    /**
     * access the list of score pages
     * @return
     */
    public Score getScore() {
        return this.data.getScore();
    }

    /**
     * access the score frame
     * @return
     */
    public ScoreDocumentData getScoreFrame() {
        return scoreFrame;
    }

    /**
     * access the sync player
     * @return
     */
    public SyncPlayer getSyncPlayer() {
        return this.syncPlayer;
    }

    /**
     * repaint the score display
     */
    public void repaintScoreDisplay() {
        if (this.getScoreFrame().getScoreDisplay() != null)
            this.getScoreFrame().getScoreDisplay().repaint();
    }

    /**
     * add a file to the list of score pages
     * @param file
     */
    public void addScorePage(File file) {
        if (this.data.addScorePage(file) != null)
            this.scoreFrame.addScorePage(file);
    }

    /**
     * add the contents of a PDF file to the score pages; the PDF's pages will be extracted and stored as PNGs
     * @param pdf
     */
    public void addScorePdf(File pdf) {
        for (ScorePage scorePage : this.data.addScorePdf(pdf))
            this.scoreFrame.addScorePage(scorePage.getFile());
    }

    /**
     * remove a score file from the project
     * @param index
     */
    public void removeScorePage(int index) {
        if (this.getScore().isEmpty())
            return;

        this.data.removeScorePage(index);                       // delete the page from the project data structure
        this.scoreFrame.removeScorePage(index);
    }

    /**
     * access the list of Audio objects
     * @return
     */
    public ArrayList<Audio> getAudio() {
        return this.data.getAudio();
    }

    /**
     * add an Audio object to the list of audios
     * @param audio
     * @return success
     */
    public boolean addAudio(Audio audio) {
        if (this.data.addAudio(audio)) {
            this.syncPlayer.addAudio(audio);
            return true;
        }
        return false;
    }

    /**
     * remove an audio file from the project
     * @param index
     */
    public void removeAudio(int index) {
        Audio audio = this.getAudio().get(index);
        this.syncPlayer.removeAudio(audio);
        this.data.removeAudio(index);
    }

    /**
     * Load annotation data from a CSV file into the MeasurePanel.
     * Opens a dialog to let the user configure column types and units.
     * @param file the CSV file
     */
    public void loadAnnotationCsv(File file) {
        CsvImportDialog dialog = new CsvImportDialog(file, this.audioFrame.getAnnotations());
        if (!dialog.showDialog())
            return;

        MeasurementData built = dialog.buildMeasurementData();
        if (built == null) {
            System.err.println("No valid annotation data found in " + file.getAbsolutePath());
            return;
        }

        System.out.println("Loaded " + built.getRowCount() + " rows from " + file.getAbsolutePath());

        MeasurementData target = dialog.getTargetMeasurementData();
        if (target != null)
            this.audioFrame.replaceAnnotation(target, built);
        else
            this.audioFrame.addAnnotation(built);

        this.tabs.setSelected(this.audioFrame);
    }

    /**
     * Save the project under its already defined filename. If it is not defined (in this.xml) it returns false.
     * @return
     */
    public boolean saveProject() {
        return this.data.saveProject();
    }

    /**
     * This saves the project in an .mpr file, basically an xml file which stores relative paths to all other project files.
     * If the MSM or MPM file was not existent in the file system, they will be created in the directory.
     * @param file
     * @return
     */
    public boolean saveProjectAs(File file) {
        return this.data.saveProjectAs(file);
    }
    /**
     * Refresh both the MSM and MPM trees to reflect a changed measure display mode.
     * Instead of rebuilding the entire tree (which loses expansion state) or reloading
     * the root (which can double-insert nodes due to ExTreeModel event ordering), we
     * reload only the structural container nodes whose children change between modes.
     */
    public void refreshTreeDisplayMode() {
        refreshMsmTreeDisplayMode();
        MpmTree mpmTree = this.getMpmTree();
        if (mpmTree != null)
            refreshMpmTreeDisplayMode(mpmTree);
    }

    /** Walk the MSM tree and reload every score node (and update note/rest/lyrics labels). */
    private void refreshMsmTreeDisplayMode() {
        MsmTreeNode root = this.msmTree.getRootNode();
        if (root != null)
            refreshMsmSubtree(root);
    }

    private void refreshMsmSubtree(MsmTreeNode node) {
        switch (node.getType()) {
            case score:
                // Reload children: flat notes ↔ measure groups depending on mode.
                // reloadNode() preserves the expansion of 'score' itself.
                this.msmTree.reloadNode(node);
                return; // reloadNode already handles the whole subtree
            case note:
            case rest:
            case lyrics:
                // Only the label text changes (PREFIX mode) – no structural change.
                this.msmTree.updateNode(node);
                return;
            default:
                // Recurse into children (global, part, header, dated, measure, …)
                for (int i = 0; i < node.getChildCount(); i++)
                    refreshMsmSubtree((MsmTreeNode) node.getChildAt(i));
        }
    }

    /** Walk the MPM tree and reload every dated-map node (and update map-entry labels). */
    private void refreshMpmTreeDisplayMode(MpmTree mpmTree) {
        MpmTreeNode root = mpmTree.getRootNode();
        if (root != null)
            refreshMpmSubtree(mpmTree, root);
    }

    private void refreshMpmSubtree(MpmTree mpmTree, MpmTreeNode node) {
        switch (node.getType()) {
            // Dated maps: children switch between flat entries and measure groups.
            // reloadNode() replaces their children entirely, so no further recursion needed.
            case articulationMap:
            case asynchronyMap:
            case dynamicsMap:
            case genericMap:
            case imprecisionMap:
            case metricalAccentuationMap:
            case ornamentationMap:
            case rubatoMap:
            case tempoMap:
                mpmTree.reloadNode(node);
                return;
            default:
                // For all other nodes (mpm, performance, global, part, dated, header,
                // style collections, measure groups, etc.) recurse into loaded children.
                for (int i = 0; i < node.getChildCount(); i++)
                    refreshMpmSubtree(mpmTree, (MpmTreeNode) node.getChildAt(i));
        }
    }
}
