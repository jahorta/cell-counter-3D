package cc3d.widgets;

import java.awt.GridBagConstraints;
import java.awt.GridLayout;
import java.util.Vector;

import javax.swing.JButton;
import javax.swing.JPanel;

import cc3d.CellCounter3DTypeVector;

public class CellCounter3DTypeGrid extends JPanel {

	/**
	 * 
	 */
	private static final long serialVersionUID = 1L;

	
	private GridBagConstraints gbc;
	private Vector<JButton> buttons;
	private Vector<CellCounter3DTypeVector> types;
	
	public CellCounter3DTypeGrid() {
		super(new GridLayout(0, 1, 5, 5));
		
		
	}
	
}