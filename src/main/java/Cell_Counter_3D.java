import cc3d.CellCounter3DGUI;
import ij.plugin.frame.PlugInFrame;

/**
 * 
 * @author Kenneth Trimmer
 */
public class Cell_Counter_3D extends PlugInFrame {

	/**
	 * 
	 */
	private static final long serialVersionUID = 1L;

	/** Creates a new instance of Cell_Counter_X */
	public Cell_Counter_3D() {
		super("Cell Counter X2");
		new CellCounter3DGUI();
	}

	public void run(String arg) {
	}

}