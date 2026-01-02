package cc3d;

import java.awt.Color;

public class CellCounter3DType {
	private String name;
	private Color color;
	
	public CellCounter3DType(String n, Color c) {
		name = n;
		color = c;
	}
	
	public Color getColor() {
		return color;
	}
	
	public void setColor(Color c) {
		this.color = c;
	}
	
	public String getName() {
		return this.name;
	}
	
	public void setName (String n) {
		this.name = n;
	}
}